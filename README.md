# Zone X

> **Sua cidade não é apenas um mapa. É o seu campo de batalha.**  
> Corra, conquiste territórios reais e transforme movimento em recompensas.

![Status](https://img.shields.io/badge/Release-Sprint%20v2.4-orange)
![Curso](https://img.shields.io/badge/ADS-Faculdade%20Senac%20Amazonas-blue)
![Geoprocessamento](https://img.shields.io/badge/Malha%20Espacial-H3%20Hexagonal-brightgreen)

---

## 📋 Descrição do Projeto

O **Zone-X** é uma plataforma móvel de **gamificação territorial e incentivo à atividade física** que converte o espaço urbano em uma arena interativa de disputa em tempo real. Por meio do rastreamento GPS integrado a uma malha espacial hexagonal (**indexação H3**), quarteirões e ruas reais tornam-se territórios disputáveis conforme o usuário corre ou caminha.

### Onde se aplica?
A solução aplica-se ao **ambiente urbano real** (ruas, avenidas, parques e áreas residenciais, validada em campo na cidade de **Manaus – AM**), atendendo simultaneamente:
* **Praticantes de corrida e caminhada** (de iniciantes a atletas urbanos) que buscam motivação contínua e recompensas reais;
* **Comércio local e varejo de proximidade (B2B)** que desejam atrair fluxo qualificado de pedestres e corredores diretamente para seus estabelecimentos.

### Justificativa e Problema Abordado
O projeto nasceu para resolver três lacunas identificadas no mercado tradicional de aplicativos fitness e no varejo urbano:
1. **Abandono precoce dos treinos:** Aplicativos convencionais baseiam-se apenas em cronômetros passivos e métricas frias (*pace*, distância e calorias), perdendo atratividade ao longo do tempo.
2. **Esforço sem retorno tangível:** Quilômetros percorridos geram apenas medalhas virtuais e curtidas (*kudos*), sem benefícios concretos para o praticante.
3. **Comércio local desconectado:** Lojas de bairro permanecem invisíveis ao fluxo diário de corredores que passam em frente às suas portas.

---

## ⚙️ Como Funciona (Jornada de Valor)

O ciclo operacional do ecossistema **Zone-X** funciona em quatro etapas:
1. **Atividade GPS:** O usuário inicia uma sessão de corrida ou caminhada e tem seu trajeto rastreado ao vivo nas ruas.
2. **Domínio de Zona:** As coordenadas geográficas são convertidas em células hexagonais reais (malha H3), permitindo conquistar novos setores ou defender áreas contra rivais.
3. **Zona Parceira:** Ao conquistar um quarteirão patrocinado por um estabelecimento local, o aplicativo desbloqueia automaticamente um cupom promocional.
4. **Conversão B2B:** O corredor resgata o desconto diretamente no balcão da loja parceira, gerando receita e tráfego físico comprovado.

---

## 🚀 Funcionalidades e Recursos Utilizados (Sprint v2.4)

* **Rastreamento GPS & Telemetria ao Vivo:** Suporte às modalidades **Corrida** e **Caminhada**, com medição contínua de distância (`km`), ritmo médio (`pace`), gasto calórico (`kcal`) e perímetros dominados (`m²`).
* **Malha Espacial Hexagonal (H3):** Uso do sistema de indexação geoespacial hierárquica H3 para dividir a cidade em hexágonos equidistantes, garantindo precisão no cálculo de rotas contínuas e zonas de influência comercial.
* **Gamificação Territorial Ativa:** Mecânicas de ataque, defesa de territórios contra outros corredores, progressão de nível e **Ranking Urbano** competitivo em tempo real.
* **Sistema de Recompensas Hiperlocais (B2B):** Zonas patrocinadas destacadas no mapa que liberam cupons de desconto imediatos ao serem dominadas.
* **Eventos e Campeonatos Urbanos:** Circuitos oficiais e disputas entre bairros com premiações em troféus digitais, kits esportivos e cupons exclusivos.

---

## 🏗️ Arquitetura e Modelagem do Sistema

Para garantir baixo acoplamento e fluidez na renderização do mapa durante a atividade física, o sistema foi estruturado em **três camadas**:

* **Camada 01 — Cliente (App Mobile & GPS):** Interface do usuário, seleção de modalidade, captura contínua de telemetria GPS e renderização dinâmica das células hexagonais sobre o mapa urbano.
* **Camada 02 — Motor de Geoprocessamento:** Conversão das rotas (`GeoJSON`) para os identificadores da malha espacial `H3`, processamento das regras de conquista/defesa e atualização do ranking urbano.
* **Camada 03 — Dados, API & B2B:** Gerenciamento de perfis de corredores, histórico de atividades, zonas patrocinadas por lojistas e emissão/validação de códigos promocionais.

### Entidades Principais do Domínio
* `Corredor` (`id: UUID`, `nivel: Int`, `calorias: Float`) — realiza uma ou mais sessões de treino.
* `Corrida` (`rotaGPS: GeoJSON`, `distanciaKm: Float`, `paceMedio: Float`) — conquista ou defende células territoriais.
* `Hexagono` (`indexH3: String`, `donoId: UUID`, `patrocinado: Bool`) — representa cada setor urbano disputável.
* `CupomParceiro` (`codigo: String`, `desconto: Int`, `lojaId: UUID`) — gerencia o benefício desbloqueado em zonas patrocinadas.

---

## 📊 Diferencial Competitivo

| Critério de Valor | Strava (Tradicional) | INTVL (Territorial) | ZONE X (Nossa Solução) |
| :--- | :--- | :--- | :--- |
| **Mecânica Principal** | Registro de *pace* e tempo | Circuitos fechados no mapa | Hexágonos ativos em tempo real |
| **Nível de Gamificação** | Medalhas passivas e *kudos* | Disputa de área sem defesa ativa | Ataque, defesa e ranking urbano |
| **Incentivo ao Corredor** | Apenas métricas pessoais | Sorteios globais esporádicos | Cupons imediatos a cada corrida |
| **Conexão Local (B2B)** | Inexistente no trajeto | Sem integração com lojas | Zonas patrocinadas no comércio |

---

## 📍 Resultados Validados em Campo (Manaus – AM)

Os testes práticos realizados na **Sprint Release v2.4** em vias urbanas de Manaus validaram a precisão da malha hexagonal e o fluxo de conversão comercial:
* **Desbloqueio em Zona Patrocinada (Av. Margarita):** Ao percorrer e conquistar o hexágono vinculado ao parceiro **Mano's Pizza**, o aplicativo exibiu o modal de conquista e liberou o cupom **`ZONEX15`** (**15% OFF** no balcão).
* **Defesa Territorial e Ranking (Av. Cosme Ferreira):** Manutenção da defesa ativa de **32 hexágonos** contra rivais locais, alcançando o **Top 12%** no Ranking Urbano da cidade.

---

## 💼 Modelo de Negócio e Evolução

* **Monetização B2B e B2C:** Zonas Parceiras Patrocinadas por lojistas locais, Eventos/Desafios financiados por marcas e Assinatura Premium (estatísticas avançadas e bônus de conquista territorial).
* **Trabalhos Futuros:** Implementação de ligas competitivas entre clãs patrocinados, notificações em tempo real de invasão de território e painéis analíticos de fluxo urbano para redes varejistas.

---

## 👥 Colaboradores

Projeto desenvolvido na disciplina de **Projeto Integrador** do Curso Superior de Tecnologia em **Análise e Desenvolvimento de Sistemas (ADS)** — **Faculdade de Tecnologia SENAC Amazonas** (Manaus – AM, 2026), sob orientação do **Prof. Carlos Bruno Lopes**.

* **João Gabriel** — *Product Owner*
* **Guilherme Chaves** — *Scrum Master*
* **Lincoln Figueiredo** — *Desenvolvedor*
* **Tales Xavier** — *Desenvolvedor*

