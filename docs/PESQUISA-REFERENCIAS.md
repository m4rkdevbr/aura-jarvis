# Pesquisa de referências (novembro de 2026)

Levantamento feito no GitHub, em documentação oficial e em fóruns (n8n, Home Assistant, Google AI, Nordic) para encontrar o que pode somar ao Aura. O Reddit quase não apareceu nas buscas. As estrelas são aproximadas.

## Top 10 priorizado

| # | Recomendação | Esforço | Referência |
|---|---|---|---|
| 1 | Modo quiosque com Device Owner e HUD em Compose Canvas com anti-burn-in (deslocamento de pixels, fundo preto, layouts alternados) | médio | developer.android.com (lock task mode), osamaalek/Kiosk-Launcher (Apache-2.0), RushB-fr/freekiosk (MIT) |
| 2 | Cancelamento de eco no Gemini Live: `VOICE_COMMUNICATION` + `AcousticEchoCanceler` + `NoiseSuppressor` + `MODE_IN_COMMUNICATION`; interrupção controlada por VAD local (`activityStart`/`activityEnd`) | baixo/médio | discuss.ai.google.dev, developer.android.com/ai/gemini/live |
| 3 | Silero VAD antes da palavra de ativação e do envio de áudio | baixo | gkonovalov/android-vad (MIT) |
| 4 | Fila BLE com backoff e `close()` correto (ou Nordic Android-BLE-Library) | baixo/médio | devzone.nordicsemi.com (GATT 133) |
| 5 | Serviço em primeiro plano robusto na One UI: `foregroundServiceType="microphone\|connectedDevice"`, início pela Activity, isenções de bateria, cão de guarda | baixo | dontkillmyapp.com/samsung |
| 6 | Trocar o Vosk por sherpa-onnx KWS ou microWakeWord treinado para "Aura", com verificação do locutor | médio | k2-fsa/sherpa-onnx (Apache-2.0), microWakeWord (Home Assistant) |
| 7 | Smart Turn v3.2 (ONNX, ~8 MB, suporta português) para decidir o fim da fala nos caminhos locais/Groq | médio | pipecat-ai/smart-turn (BSD-2) |
| 8 | Métricas de latência por turno no HUD (fim da fala → primeiro áudio, ferramentas, RTT) | baixo | Hugging Face, "Voice Agent Latency Playbook" |
| 9 | OBD-II (ELM327) para o painel do carro e perguntas por voz | baixo/médio | eltonvs/kotlin-obd-api (Apache-2.0) |
| 10 | n8n só como servidor MCP para ferramentas lentas e assíncronas; memória com validade temporal (ideias do mem0/Graphiti) em Room + sqlite-vec; Kokoro pt-BR via sherpa-onnx como voz offline | baixo / médio | docs.n8n.io (MCP Server Trigger), mem0, Graphiti |

## Conclusões importantes

- **n8n:** não deve ficar no caminho da conversa. O overhead de fila impede respostas abaixo de 1 s. Faz sentido como servidor MCP (o Aura já é cliente MCP) para CRM, planilhas, rotinas e webhooks que geram avisos proativos.
- **HUD:** não existe HUD "Jarvis" em Compose com tração. O melhor caminho é construir um próprio em Compose Canvas, que é mais leve que um WebView com Three.js.
- **Memória:** mem0, Letta e Graphiti são servidores Python. Aproveitar as ideias (extração de fatos com ADD/UPDATE/DELETE, validade temporal), não as dependências.
- **Gemini Live:** o App Check do Firebase AI Logic passa a ser obrigatório em julho de 2026. Conferir os nomes de modelo atuais antes de migrar.
- **Óculos:** MentraOS (MIT) e Meta Wearables Device Access Toolkit (oficial, minSdk 29) são caminhos para suportar outros óculos no futuro.
- **Carro VW:** Exlap/mqb-pm só funciona em MIB2 e está parado. OBD-II é o caminho viável.

## Descartados

| Projeto | Motivo |
|---|---|
| OpenGlass | abandonado |
| Noa (Brilliant Labs) | parado desde 2024 |
| Porcupine | proprietário |
| openWakeWord no Android | pesado, só com porte comunitário |
| LiveKit e Pipecat como orquestradores | exigem servidor |
| Letta e Zep no aparelho | exigem servidor |
| n8n no caminho crítico da voz | latência alta demais |
