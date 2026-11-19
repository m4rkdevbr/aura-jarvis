# Roadmap

O que já existe, o que está em teste e o que vem. As issues no GitHub seguem estes marcos. Quer pegar um item? Comente na issue ou abra uma nova.

Legenda: ✅ pronto · 🧪 pronto, em teste no hardware · 🔜 próximo · 💡 ideia aberta

## Fundação (versão 1.x)

| | Item |
|---|---|
| ✅ | Conexão BLE com os óculos QC/oudmon: bateria, hora, foto, vídeo, áudio, encontrar, Wi-Fi e importação de mídia |
| ✅ | Protocolo documentado do zero, com testes |
| ✅ | Palavra "Aura" offline (Vosk) |
| ✅ | Conversa ao vivo com interrupção (Gemini Live) |
| 🧪 | Conversa sem limite de tempo: troca de conexão antes dos 58 minutos e depois de quedas de rede, sem a pessoa perceber |
| ✅ | Óculos como fone Bluetooth na conversa, sem bipes |
| 🧪 | Foto IA com retomada de pedaços e captura compartilhada |
| ✅ | Foco na voz: redutor de ruído e impressão vocal no aparelho |
| ✅ | Cérebro único com cerca de 50 ferramentas |
| ✅ | 20 frameworks de raciocínio e 11 skills |
| ✅ | Memória de longo prazo e arquivo de contexto |
| 🧪 | Aprendizado automático depois de cada conversa |
| ✅ | IA local (LFM3-Omni com llama.cpp) |
| 🧪 | IA local rápida: Gemma 4 E2B dentro do app com LiteRT-LM (GPU ou CPU), com as ferramentas da Aura |
| ✅ | Celular: agenda, SMS, ligação, notificações, arquivos, tela, apps |
| 🧪 | Busca dentro de apps (YouTube, Spotify, Maps, Play Store) e toque na tela |
| ✅ | E-mail, WhatsApp e Telegram |
| ✅ | Conexões MCP com OAuth e plugins |
| 🧪 | Proatividade: manhã, compromissos com rota, noite, mensagens, bateria |
| 🧪 | Autodiagnóstico e autocorreção |

## Aparelho dedicado e Modo Jarvis (versão 1.2)

| | Item |
|---|---|
| ✅ | Modo Jarvis: HUD em tela cheia (reator, painéis, barra e dock), anti burn-in e brilho noturno |
| ✅ | Um cérebro principal (Gemini) e reservas em ordem fixa, com pausa automática para provedor que falha |
| ✅ | LFM3 não sobe sozinho (só no modo "Tudo só no celular"): ~1 GB de RAM a menos |
| ✅ | Latência medida (fim da fala → primeiro áudio) e mostrada no HUD |
| 🧪 | Fim de turno rápido no Live (400 ms de silêncio) e microfone em blocos de 40 ms |
| ✅ | Memória temporal: um fato novo no mesmo assunto encerra o antigo e guarda o histórico |
| ✅ | Voz offline de reserva (motor Google, voz pt-BR instalada) e fala imediata sem internet |
| ✅ | Consumo: orbe com ritmo limitado, "Aura" por gramática, reconexão dos óculos em espera |
| 🔜 | Modo quiosque com Device Owner (Aura como tela inicial, sem matança de processos da Samsung) |
| 🔜 | Detector de voz (Silero VAD) antes da palavra "Aura" e interrupção por VAD local |
| 🔜 | Painel do carro via OBD-II (ELM327) |
| 🔜 | n8n como servidor MCP para tarefas lentas |

## Próximos passos (versão 2.0)

### Qualidade e base
- 🔜 Dividir `AuraSession` e `GlassesClient` em peças menores
- 🔜 Simulador dos óculos (BLE falso) para testar sem hardware
- 🔜 Testes instrumentados e CI com emulador
- 🔜 Build reproduzível para Linux e macOS (script `gradlew` e modelos baixados automaticamente)
- 🔜 Lançamentos assinados no GitHub Releases e no F-Droid
- 🧪 Telemetria local de latência: fim da fala → primeiro áudio e tempo de ferramenta já no HUD; falta separar ouvir/pensar/falar

### Inteligência
- 🔜 Memória semântica com embeddings no aparelho e busca por significado
- 🔜 Linha do tempo pessoal: "o que eu fiz ontem à tarde?", "onde eu estava quando falei com o João?"
- 🔜 Reflexão diária: a Aura revisa o dia, consolida a memória e propõe melhorias no próprio comportamento
- 🔜 Tarefas longas: acompanhar algo por dias (um pedido, uma resposta, um prazo) e voltar a você
- 🔜 Roteador de modelos: escolher o modelo pelo tipo de pedido, custo e latência
- 💡 Planejamento com várias etapas e checkpoints confirmados por você

### Visão
- 🔜 "Onde deixei minhas chaves?": memória visual das últimas horas, opcional e só no aparelho
- 🔜 Modo observador opcional: dicas proativas pela câmera, com controle de bateria
- 💡 Reconhecer pessoas que você cadastrou, com consentimento explícito
- 💡 Ler e preencher formulários do mundo real (contas, boletos) com confirmação

### Celular e apps
- 🔜 Mais buscas diretas: Netflix, iFood, Uber, Waze, Mercado Livre
- 🔜 Automação por acessibilidade com roteiros seguros e revisáveis (nunca pagar ou enviar sem você)
- 🔜 Integração com Google Agenda, Gmail e Drive sem passar pelo Zapier
- 💡 Casa inteligente: Home Assistant e Google Home por MCP

### Óculos
- 🔜 Camada de adaptadores, para cada modelo de óculos ser um plugin
- 💡 Adaptadores para Ray-Ban Meta, Brilliant Frame, Even Realities G1, Mentra e outros
- 💡 Mostrar texto em óculos com tela (HUD)

### Pessoas
- 🔜 Documentação e interface em inglês e espanhol
- 🔜 Voz em vários idiomas
- 🔜 Catálogo comunitário de skills e plugins
- 💡 Modo família: várias pessoas, cada uma com a própria memória

## Como ajudar agora

As formas mais valiosas de contribuir hoje:

1. **Testar com os seus óculos** e relatar o que aconteceu, com o registro de Diagnóstico.
2. **Documentar um modelo de óculos** que ainda não está na lista.
3. **Escrever uma skill** em Markdown para uma rotina do seu dia a dia.
4. **Traduzir** a documentação e a interface.
5. **Pegar uma issue** marcada com `boa primeira issue`.

Veja [CONTRIBUTING.md](../CONTRIBUTING.md).
