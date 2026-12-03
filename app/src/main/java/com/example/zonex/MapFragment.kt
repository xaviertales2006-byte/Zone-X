package com.example.zonex

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.zonex.network.PointDto
import com.example.zonex.network.ConquerPolygonRequest
import com.example.zonex.network.RetrofitClient
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.DelayedMapListener
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import java.io.File
import kotlin.math.abs
import kotlin.math.cos

class MapFragment : Fragment() {

    companion object {
        private const val TAG = "MapFragment"
        private const val CURRENT_USER_ID = 1L
        private const val DEFAULT_ACTIVITY_ID = 1L
        private const val SEARCH_RADIUS_METERS = 600.0

        // Posição inicial enquanto o GPS não responde (Manaus - AM)
        private val DEFAULT_CENTER = GeoPoint(-3.1190, -60.0217)

        private const val MAX_ACCURACY_METERS = 25f      // ignora leituras de GPS muito imprecisas
        private const val MIN_STEP_METERS = 3f           // deslocamento mínimo para contar como movimento
        private const val MIN_LOOP_METERS = 150f         // distância mínima para fechar circuito sozinho
        private const val CLOSE_LOOP_RADIUS_METERS = 20f // raio para considerar que voltou ao ponto inicial
        private const val MIN_ZONE_AREA_M2 = 300.0       // área mínima para virar uma zona conquistada

        private val ZONE_FILL = Color.parseColor("#4D00E5FF")   // ciano translúcido
        private val ZONE_STROKE = Color.parseColor("#00E5FF")   // ciano sólido
    }

    private var mapView: MapView? = null
    private var userMarker: Marker? = null
    private var routeLine: Polyline? = null

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private var lastKnownLocation: Location? = null
    private var lastRunLocation: Location? = null
    private var hasCenteredOnUser = false

    // Estado da atividade
    private var isRunning = false
    private var secondsElapsed = 0
    private var totalDistanceMeters = 0f
    private var currentLoopDistanceMeters = 0f
    private var sessionConqueredZones = 0
    private var sessionAreaM2 = 0.0
    private val timerHandler = Handler(Looper.getMainLooper())

    // Rota atual da corrida
    private val routePoints = mutableListOf<GeoPoint>()

    // Elementos da UI
    private var tvTimer: TextView? = null
    private var tvDistance: TextView? = null
    private var tvUserZones: TextView? = null
    private var tvPace: TextView? = null
    private var hudCard: MaterialCardView? = null
    private var toggleGroup: MaterialButtonToggleGroup? = null
    private var btnStartRun: androidx.appcompat.widget.AppCompatButton? = null
    private var fabLocation: FloatingActionButton? = null
    private var btnSettings: FloatingActionButton? = null

    // Solicitação de permissões de GPS
    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseLocationGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fineLocationGranted || coarseLocationGranted) {
            startLocationUpdates()
            centerOnLastKnownLocation()
        } else {
            Toast.makeText(
                requireContext(),
                "Permissão de GPS necessária para rastrear e conquistar territórios.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (isRunning) {
                secondsElapsed++
                val hours = secondsElapsed / 3600
                val minutes = (secondsElapsed % 3600) / 60
                val seconds = secondsElapsed % 60

                if (hours > 0) {
                    tvTimer?.text = String.format("%02d:%02d:%02d", hours, minutes, seconds)
                } else {
                    tvTimer?.text = String.format("00:%02d:%02d", minutes, seconds)
                }

                // Atualiza pace médio (min/km)
                if (totalDistanceMeters > 0) {
                    val paceSecondsPerKm = (secondsElapsed / (totalDistanceMeters / 1000f)).toInt()
                    val paceMin = paceSecondsPerKm / 60
                    val paceSec = paceSecondsPerKm % 60
                    tvPace?.text = String.format("%d'%02d\" /km", paceMin, paceSec)
                }

                timerHandler.postDelayed(this, 1000)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        // Configuração do OpenStreetMap (precisa acontecer antes de criar o MapView)
        val appContext = requireContext().applicationContext
        val cfg = Configuration.getInstance()
        cfg.load(appContext, appContext.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        cfg.userAgentValue = appContext.packageName
        cfg.setOsmdroidBasePath(File(appContext.cacheDir, "osmdroid"))
        cfg.setOsmdroidTileCache(File(appContext.cacheDir, "osmdroid/tiles"))

        return inflater.inflate(R.layout.fragment_map, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Ajuste da barra de status
        val statusBarSpacer = view.findViewById<View>(R.id.statusBarSpacer)
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val spacerParams = statusBarSpacer.layoutParams
            spacerParams.height = systemBars.top
            statusBarSpacer.layoutParams = spacerParams
            insets
        }

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        // Vincular componentes da UI
        tvTimer = view.findViewById(R.id.tvTimer)
        tvDistance = view.findViewById(R.id.tvDistance)
        tvUserZones = view.findViewById(R.id.tvUserZones)
        tvPace = view.findViewById(R.id.tvPace)
        hudCard = view.findViewById(R.id.hudCard)
        toggleGroup = view.findViewById(R.id.toggleGroup)
        btnStartRun = view.findViewById(R.id.btnStartRun)
        fabLocation = view.findViewById(R.id.fabLocation)
        btnSettings = view.findViewById(R.id.btnSettings)

        setupMap(view.findViewById(R.id.mapView))

        val btnRun = view.findViewById<MaterialButton>(R.id.btnRun)
        val btnWalk = view.findViewById<MaterialButton>(R.id.btnWalk)

        toggleGroup?.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                val context = requireContext()
                if (checkedId == R.id.btnRun) {
                    btnRun.setTextColor(ContextCompat.getColor(context, R.color.zx_text_primary))
                    btnRun.setIconTintResource(R.color.zx_text_primary)
                    btnWalk.setTextColor(ContextCompat.getColor(context, R.color.zx_text_secondary))
                    btnWalk.setIconTintResource(R.color.zx_text_secondary)
                } else if (checkedId == R.id.btnWalk) {
                    btnWalk.setTextColor(ContextCompat.getColor(context, R.color.zx_text_primary))
                    btnWalk.setIconTintResource(R.color.zx_text_primary)
                    btnRun.setTextColor(ContextCompat.getColor(context, R.color.zx_text_secondary))
                    btnRun.setIconTintResource(R.color.zx_text_secondary)
                }
            }
        }

        // Botão flutuante para recentralizar no usuário
        fabLocation?.setOnClickListener {
            val loc = lastKnownLocation
            if (loc != null) {
                mapView?.controller?.setZoom(16.5)
                mapView?.controller?.animateTo(GeoPoint(loc.latitude, loc.longitude))
            } else {
                Toast.makeText(requireContext(), "Obtendo posição GPS...", Toast.LENGTH_SHORT).show()
                checkAndRequestLocationPermission()
            }
        }

        // Ação Iniciar / Finalizar Corrida
        btnStartRun?.setOnClickListener {
            if (!isRunning) startRun() else finishRun()
        }

        // Pede permissão de GPS e começa a acompanhar a posição
        checkAndRequestLocationPermission()
    }

    // ------------------------------------------------------------------
    // MAPA (OpenStreetMap + filtro escuro)
    // ------------------------------------------------------------------

    private fun setupMap(mv: MapView) {
        mapView = mv

        mv.setTileSource(TileSourceFactory.MAPNIK)
        mv.setMultiTouchControls(true)
        mv.setTilesScaledToDpi(true)
        mv.setMinZoomLevel(3.0)
        mv.setMaxZoomLevel(19.0)
        mv.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)

        // Estilo Sci-Fi Dark Mode: inverte as cores dos tiles claros do OSM
        mv.overlayManager.tilesOverlay.setColorFilter(darkTilesFilter())

        mv.controller.setZoom(16.0)
        mv.controller.setCenter(DEFAULT_CENTER)

        // Toque longo no mapa abre a Zona Patrocinada (o OSM não tem toque em POIs como o Google Maps)
        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean = false

            override fun longPressHelper(p: GeoPoint?): Boolean {
                SponsorBottomSheetDialogFragment.newInstance("Zona Parceira")
                    .show(childFragmentManager, "SponsorBottomSheet")
                return true
            }
        })
        mv.overlays.add(0, eventsOverlay)

        // Recarrega territórios quando o usuário move ou dá zoom no mapa
        mv.addMapListener(DelayedMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                reloadTerritoriesAtCenter()
                return false
            }

            override fun onZoom(event: ZoomEvent?): Boolean {
                reloadTerritoriesAtCenter()
                return false
            }
        }, 600L))

        // Restaura e desenha as zonas conquistadas salvas no aparelho
        loadConqueredPolygonsLocal().forEach { addZoneOverlay(it) }
        tvUserZones?.text = "0 Conquistadas"
    }

    private fun reloadTerritoriesAtCenter() {
        val center = mapView?.mapCenter ?: return
        fetchVisibleTerritories(center.latitude, center.longitude, SEARCH_RADIUS_METERS)
    }

    /** Inverte as cores (claro -> escuro) mantendo a água azulada, estilo "dark mode". */
    private fun darkTilesFilter(): ColorMatrixColorFilter {
        val invert = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        // Rotação de matiz de 180°: devolve o azul para a água e o verde para os parques
        val hue180 = ColorMatrix(
            floatArrayOf(
                -0.574f, 1.430f, 0.144f, 0f, 0f,
                0.426f, 0.430f, 0.144f, 0f, 0f,
                0.426f, 1.430f, -0.856f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        // Escurece um pouco e puxa para o azul-marinho do app
        val dim = ColorMatrix(
            floatArrayOf(
                0.85f, 0f, 0f, 0f, 0f,
                0f, 0.85f, 0f, 0f, 0f,
                0f, 0f, 0.95f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val result = ColorMatrix(invert)
        result.postConcat(hue180)
        result.postConcat(dim)
        return ColorMatrixColorFilter(result)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** Mantém a bolinha do usuário sempre acima das zonas e da rota. */
    private fun keepMarkerOnTop() {
        val mv = mapView ?: return
        val marker = userMarker ?: return
        mv.overlays.remove(marker)
        mv.overlays.add(marker)
    }

    private fun updateUserMarker(location: Location) {
        val mv = mapView ?: return
        val position = GeoPoint(location.latitude, location.longitude)

        var marker = userMarker
        if (marker == null) {
            marker = Marker(mv)
            val dot = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00E5FF"))
                setStroke(dp(3), Color.WHITE)
                setSize(dp(22), dp(22))
            }
            marker.icon = dot
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            marker.setOnMarkerClickListener { _, _ -> true }
            userMarker = marker
            mv.overlays.add(marker)
        }
        marker.position = position
        mv.invalidate()
    }

    /** Desenha uma zona conquistada (polígono ciano) no mapa. */
    private fun addZoneOverlay(zonePoints: List<GeoPoint>) {
        val mv = mapView ?: return
        val polygon = Polygon()
        polygon.setPoints(ArrayList(zonePoints))
        polygon.fillPaint.color = ZONE_FILL
        polygon.outlinePaint.color = ZONE_STROKE
        polygon.outlinePaint.strokeWidth = 6f
        polygon.setOnClickListener { clicked, _, _ ->
            showTerritoryDetail(clicked)
            true
        }
        mv.overlays.add(polygon)
        keepMarkerOnTop()
        mv.invalidate()
    }

    private fun showTerritoryDetail(polygon: Polygon) {
        val areaVal = polygonAreaM2(polygon.points).toInt()
        TerritoryDetailBottomSheet.newInstance(
            zoneName = "Quarteirão Central",
            ownerName = "Lincoln Silva",
            area = "Área: Aprox. $areaVal m²",
            level = "Nível 4"
        ).show(childFragmentManager, "TerritoryDetail")
    }

    // ------------------------------------------------------------------
    // CORRIDA
    // ------------------------------------------------------------------

    private fun startRun() {
        isRunning = true
        view?.keepScreenOn = true // evita a tela apagar e o GPS parar durante a corrida
        toggleGroup?.visibility = View.GONE
        btnSettings?.visibility = View.GONE
        hudCard?.visibility = View.VISIBLE
        fabLocation?.visibility = View.VISIBLE

        btnStartRun?.text = "FINALIZAR ATIVIDADE"
        btnStartRun?.setBackgroundResource(R.drawable.bg_btn_stop_run)
        btnStartRun?.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_lock, 0, 0, 0)

        // Reseta estado da corrida
        secondsElapsed = 0
        totalDistanceMeters = 0f
        currentLoopDistanceMeters = 0f
        sessionConqueredZones = 0
        sessionAreaM2 = 0.0
        tvTimer?.text = "00:00:00"
        tvDistance?.text = "0.00 km"
        tvUserZones?.text = "0 Conquistadas"
        tvPace?.text = "0'00\" /km"

        // Nova rota (as zonas já conquistadas permanecem no mapa)
        routePoints.clear()
        lastRunLocation = null
        lastKnownLocation?.let {
            routePoints.add(GeoPoint(it.latitude, it.longitude))
            lastRunLocation = it
        }
        routeLine?.let { mapView?.overlays?.remove(it) }
        val line = Polyline()
        line.outlinePaint.color = ZONE_STROKE
        line.outlinePaint.strokeWidth = 8f
        line.setPoints(ArrayList(routePoints))
        routeLine = line
        mapView?.overlays?.add(line)
        keepMarkerOnTop()
        mapView?.invalidate()

        timerHandler.post(timerRunnable)

        // Garante que o GPS está ativo
        checkAndRequestLocationPermission()
    }

    private fun finishRun() {
        // Ao finalizar, o percurso feito vira uma zona (fechando o circuito automaticamente)
        if (routePoints.size >= 3) {
            val area = polygonAreaM2(routePoints)
            if (area >= MIN_ZONE_AREA_M2) {
                registerZone(routePoints.toList(), currentLoopDistanceMeters, area)
                Toast.makeText(requireContext(), "Território Conquistado!", Toast.LENGTH_SHORT).show()
            } else if (sessionConqueredZones == 0) {
                Toast.makeText(
                    requireContext(),
                    "Percurso sem área fechada: faça um circuito para conquistar uma zona.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        // Métricas para o resumo
        val distStr = String.format("%.2f KM", totalDistanceMeters / 1000f)
        val timeStr = tvTimer?.text?.toString() ?: "00:00:00"
        val paceStr = tvPace?.text?.toString() ?: "0'00\" /KM"
        val areaStr = "${sessionAreaM2.toInt()} m²"
        val xpStr = "+${sessionConqueredZones * 350 + (totalDistanceMeters / 10).toInt()} XP"
        val zonesStr = "$sessionConqueredZones ZONA${if (sessionConqueredZones != 1) "S" else ""}"

        val victoryDialog = VictoryDialogFragment.newInstance(
            distance = distStr,
            time = timeStr,
            pace = paceStr,
            xp = xpStr,
            area = areaStr,
            zones = zonesStr
        )
        victoryDialog.show(childFragmentManager, "VictoryDialog")

        isRunning = false
        view?.keepScreenOn = false
        toggleGroup?.visibility = View.VISIBLE
        btnSettings?.visibility = View.VISIBLE
        hudCard?.visibility = View.GONE
        fabLocation?.visibility = View.GONE

        btnStartRun?.text = "INICIAR CORRIDA"
        btnStartRun?.setBackgroundResource(R.drawable.bg_btn_start_run)
        btnStartRun?.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_run, 0, 0, 0)

        // Remove a linha da rota (as zonas ficam salvas e desenhadas)
        routeLine?.let { mapView?.overlays?.remove(it) }
        routeLine = null
        routePoints.clear()
        lastRunLocation = null
        mapView?.invalidate()

        timerHandler.removeCallbacks(timerRunnable)
    }

    /** Desenha, salva no aparelho e envia ao backend uma zona conquistada. */
    private fun registerZone(zonePoints: List<GeoPoint>, distanceMeters: Float, areaM2: Double) {
        addZoneOverlay(zonePoints)
        saveConqueredPolygonLocal(zonePoints)
        submitPolygonToApi(zonePoints, distanceMeters)

        sessionConqueredZones++
        sessionAreaM2 += areaM2
        tvUserZones?.text = "$sessionConqueredZones Conquistadas"
    }

    private fun handleRunLocation(location: Location) {
        val previous = lastRunLocation
        if (previous != null) {
            val step = location.distanceTo(previous)
            // Ignora o "tremor" do GPS parado
            val minStep = maxOf(MIN_STEP_METERS, if (location.hasAccuracy()) location.accuracy * 0.5f else 0f)
            if (step < minStep) return

            totalDistanceMeters += step
            currentLoopDistanceMeters += step
            tvDistance?.text = String.format("%.2f km", totalDistanceMeters / 1000f)
        }
        lastRunLocation = location

        routePoints.add(GeoPoint(location.latitude, location.longitude))
        routeLine?.setPoints(ArrayList(routePoints))
        mapView?.invalidate()

        checkLoopClosure(location)
    }

    /**
     * Mecânica Paper.io: se o usuário volta ao ponto inicial depois de percorrer
     * uma distância mínima e o circuito tem área, a zona é conquistada na hora.
     */
    private fun checkLoopClosure(currentLocation: Location) {
        if (routePoints.size < 3 || currentLoopDistanceMeters < MIN_LOOP_METERS) return

        val start = routePoints.first()
        val results = FloatArray(1)
        Location.distanceBetween(
            currentLocation.latitude, currentLocation.longitude,
            start.latitude, start.longitude,
            results
        )
        if (results[0] >= CLOSE_LOOP_RADIUS_METERS) return

        val area = polygonAreaM2(routePoints)
        if (area < MIN_ZONE_AREA_M2) return // ida e volta pela mesma rua não forma área

        registerZone(routePoints.toList(), currentLoopDistanceMeters, area)
        Toast.makeText(requireContext(), "Território Conquistado!", Toast.LENGTH_SHORT).show()

        // Recomeça a rota a partir daqui para permitir novas conquistas
        routePoints.clear()
        routePoints.add(GeoPoint(currentLocation.latitude, currentLocation.longitude))
        routeLine?.setPoints(ArrayList(routePoints))
        currentLoopDistanceMeters = 0f
        mapView?.invalidate()
    }

    /** Área aproximada (m²) de um polígono em coordenadas geográficas. */
    private fun polygonAreaM2(pts: List<GeoPoint>): Double {
        if (pts.size < 3) return 0.0
        val meanLat = pts.sumOf { it.latitude } / pts.size
        val metersPerDegLon = 111_320.0 * cos(Math.toRadians(meanLat))
        val metersPerDegLat = 110_540.0
        val refLon = pts[0].longitude
        val refLat = pts[0].latitude

        var sum = 0.0
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val x1 = (a.longitude - refLon) * metersPerDegLon
            val y1 = (a.latitude - refLat) * metersPerDegLat
            val x2 = (b.longitude - refLon) * metersPerDegLon
            val y2 = (b.latitude - refLat) * metersPerDegLat
            sum += x1 * y2 - x2 * y1
        }
        return abs(sum) / 2.0
    }

    // ------------------------------------------------------------------
    // GPS
    // ------------------------------------------------------------------

    private fun checkAndRequestLocationPermission() {
        val fine = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED) {
            startLocationUpdates()
            centerOnLastKnownLocation()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    /** Move a câmera rapidamente para a última posição conhecida do aparelho. */
    @SuppressLint("MissingPermission")
    private fun centerOnLastKnownLocation() {
        if (hasCenteredOnUser) return
        fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null && view != null && !hasCenteredOnUser) {
                mapView?.controller?.setZoom(16.5)
                mapView?.controller?.animateTo(GeoPoint(loc.latitude, loc.longitude))
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (locationCallback != null) return

        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
            .setMinUpdateIntervalMillis(1500L)
            .setMinUpdateDistanceMeters(3.0f)
            .build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return

                // Filtro de precisão do GPS (ignora instabilidades e desvios irreais)
                if (location.hasAccuracy() && location.accuracy > MAX_ACCURACY_METERS) return

                updateUserMarker(location)

                if (isRunning) handleRunLocation(location)

                lastKnownLocation = location

                // Centraliza no usuário na primeira leitura válida
                if (!hasCenteredOnUser) {
                    hasCenteredOnUser = true
                    mapView?.controller?.setZoom(16.5)
                    mapView?.controller?.animateTo(GeoPoint(location.latitude, location.longitude))
                    fetchVisibleTerritories(location.latitude, location.longitude, SEARCH_RADIUS_METERS)
                }
            }
        }

        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback!!,
            Looper.getMainLooper()
        )
    }

    private fun stopLocationUpdates() {
        locationCallback?.let {
            fusedLocationClient.removeLocationUpdates(it)
            locationCallback = null
        }
    }

    // ------------------------------------------------------------------
    // BACKEND
    // ------------------------------------------------------------------

    /** Busca os territórios visíveis no backend via Retrofit. */
    private fun fetchVisibleTerritories(lat: Double, lng: Double, radiusMeters: Double) {
        if (view == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    RetrofitClient.apiService.getVisibleTerritories(lat, lng, radiusMeters)
                }

                if (response.isSuccessful && response.body() != null) {
                    val data = response.body()!!
                    // A renderização por hexágonos do backend foi substituída pelas zonas livres (Paper.io).
                    Log.i(TAG, "Territórios visíveis (Hexágonos antigos) recebidos: ${data.hexagonos.size}")
                } else {
                    Log.w(TAG, "Erro ao buscar territórios: código ${response.code()}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Falha de conexão com o backend: ${e.message}")
            }
        }
    }

    /** Envia a zona conquistada para a API. */
    private fun submitPolygonToApi(zonePoints: List<GeoPoint>, distanceCovered: Float) {
        if (view == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val pointDtos = zonePoints.map { PointDto(it.latitude, it.longitude) }
                val request = ConquerPolygonRequest(
                    atividadeId = DEFAULT_ACTIVITY_ID,
                    pontos = pointDtos,
                    distanciaMetros = distanceCovered
                )
                val response = withContext(Dispatchers.IO) {
                    RetrofitClient.apiService.conquerPolygon(
                        userId = CURRENT_USER_ID,
                        request = request
                    )
                }

                if (response.isSuccessful) {
                    Log.i(TAG, "Zona conquistada e registrada com sucesso no backend!")
                } else {
                    Log.w(TAG, "Falha ao registrar zona: HTTP ${response.code()}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Erro de rede ao enviar zona: ${e.message}")
            }
        }
    }

    // ------------------------------------------------------------------
    // CICLO DE VIDA
    // ------------------------------------------------------------------

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
    }

    override fun onPause() {
        mapView?.onPause()
        super.onPause()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        timerHandler.removeCallbacks(timerRunnable)
        stopLocationUpdates()
        mapView?.onDetach()
        mapView = null
        userMarker = null
        routeLine = null
    }

    // ------------------------------------------------------------------
    // CACHE LOCAL DAS ZONAS (continua funcionando mesmo com o servidor fora do ar)
    // ------------------------------------------------------------------

    private fun saveConqueredPolygonLocal(zonePoints: List<GeoPoint>) {
        val prefs = requireContext().getSharedPreferences("zonex_polygons_cache", Context.MODE_PRIVATE)
        val existing = loadConqueredPolygonsLocal().toMutableList()
        existing.add(zonePoints)

        val dtos = existing.map { list -> list.map { PointDto(it.latitude, it.longitude) } }
        prefs.edit().putString("polygons", Gson().toJson(dtos)).apply()
    }

    private fun loadConqueredPolygonsLocal(): List<List<GeoPoint>> {
        val prefs = requireContext().getSharedPreferences("zonex_polygons_cache", Context.MODE_PRIVATE)
        val json = prefs.getString("polygons", null) ?: return emptyList()
        val type = object : TypeToken<List<List<PointDto>>>() {}.type

        return try {
            val dtos: List<List<PointDto>> = Gson().fromJson(json, type) ?: emptyList()
            dtos.map { list -> list.map { GeoPoint(it.latitude, it.longitude) } }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
