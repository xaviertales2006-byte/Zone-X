package com.example.zonex.network

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {
    // Backend hospedado no Render (HTTPS).
    // Para testar localmente no emulador use http://10.0.2.2:8080/ (e reative o cleartext no Manifest).
    private const val BASE_URL = "https://zonex-backend-8f9k.onrender.com/"

    // O plano gratuito do Render "dorme" após inatividade e a primeira requisição pode levar ~1 min
    // para acordar o servidor. O timeout padrão (10s) fazia o app falhar nesse caso.
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val apiService: ZoneXApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(httpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ZoneXApiService::class.java)
    }
}
