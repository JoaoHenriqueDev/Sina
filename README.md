# Sina

**O aviso que chega antes do Pix.**

O Sina é um app Android que protege pessoas idosas de golpes recebidos por SMS e WhatsApp. Quando chega uma mensagem suspeita, a pessoa vê na hora um aviso claro do que fazer, e um familiar é avisado no celular dele e por e-mail.

Projeto do **Hack Brasil 2026**, trilha **Cibersegurança**.

| | |
| --- | --- |
| Demonstração no navegador, sem instalar nada | https://sina.ia.br/demo/ |
| Site | https://sina.ia.br |
| Vídeo de apresentação | https://youtu.be/tNRLeLgKTwI |

![Pessoa protegida recebe o aviso de golpe e o familiar é avisado ao mesmo tempo](docs/img/demo-golpe.png)

## O problema

O Brasil registrou **2.261.055 casos de estelionato em 2025**, um recorde: cerca de 4 por minuto, com crescimento de 429,8% desde 2018 (20º Anuário Brasileiro de Segurança Pública). Muitos golpes começam com uma mensagem como esta:

> Oi mãe, mudei de número, salva esse aqui. Preciso pagar um boleto hoje e meu app do banco travou. Consegue me fazer um Pix de R$ 1.850,00? Amanhã te devolvo.

O golpe usa pressa, medo e carinho. Pessoas idosas são o alvo preferido, e quase nunca têm alguém por perto na hora de decidir se pagam ou não. Os filtros de spam das operadoras e do WhatsApp não pegam esse tipo de mensagem, porque ela parece uma conversa normal de família.

## A solução

O Sina fica no celular da pessoa protegida e confere cada notificação de SMS e WhatsApp que chega:

1. **A mensagem chega.** O app lê só o texto que aparece na notificação. Ele não abre conversas e não usa a API do WhatsApp.
2. **Os dados pessoais saem de cena, no próprio celular.** O nome de quem mandou, telefones, CPF, e-mails, valores, links e códigos viram marcadores como `[NOME]`, `[VALOR]` e `[TELEFONE]` antes de qualquer envio.
3. **O celular confere primeiro.** Regras com ID e um filtro com IA rodam no próprio aparelho. Se uma regra forte e o filtro concordam que é golpe, o aviso aparece na hora, mesmo sem internet (veja [Proteção no próprio celular](#proteção-no-próprio-celular)).
4. **A inteligência artificial na nuvem confirma.** O texto anonimizado vai para a API, que devolve o veredito: golpe, suspeita ou mensagem normal, com o tipo de golpe e a certeza. A nuvem só pode aumentar o alerta do celular, nunca baixar.
5. **A pessoa é avisada.** Se for golpe, aparece um aviso grande, em linguagem simples, dizendo o que fazer: "Não faça o Pix. Ligue para seu familiar no número de sempre."
6. **A família fica sabendo.** O familiar ligado recebe uma notificação e um e-mail com o tipo do golpe, um resumo e um trecho sem dados pessoais, e pode ligar para a pessoa com um toque.
7. **Se a pessoa já pagou, o app ajuda.** O botão vermelho "Fiz um Pix e acho que foi golpe" mostra o passo a passo (ligar para o banco e pedir a contestação do Pix, guardar o comprovante, não apagar a conversa, registrar o boletim de ocorrência e trocar senhas) e avisa a família na hora, sem passar pela IA. O app não promete a devolução: quem decide é o banco.
8. **Dá para conferir uma mensagem na mão.** No botão "Conferir uma mensagem", ou pelo menu Compartilhar de outro app, a pessoa escolhe um print ou cola o texto. O print é lido no próprio celular (reconhecimento de texto do ML Kit) e não é guardado; o texto passa pelo mesmo anonimizador, pelas regras e pelo filtro do celular e vai para a API, com a resposta na hora. Sem internet, aparece só o resultado das regras do celular. A família é avisada pela mesma regra de sempre (golpe com certeza de pelo menos 0,8).
9. **A proteção é vigiada.** Se o celular da pessoa protegida parar de mandar sinal por 30 minutos, por exemplo porque o acesso às notificações foi desligado, o familiar é avisado.

Há dois papéis, cada um no seu celular:

- **Pessoa protegida:** aceita a privacidade, faz um cadastro rápido, libera o acesso às notificações e mostra um código ou QR para ligar o familiar.
- **Familiar:** faz o cadastro, digita ou escaneia o código e passa a receber os alertas, o histórico e o estado da proteção.

![Detalhe do alerta no celular do familiar](docs/img/demo-detalhe.png)

### Proteção no próprio celular

Antes de qualquer envio, o app confere a mensagem já anonimizada com duas peças que rodam no aparelho:

- **Regras com ID** ([`ScamRules.kt`](app/app/src/main/java/br/ia/sina/protection/ScamRules.kt)): 12 regras fortes, como "conta segura", "motoboy busca o cartão", pedido de senha ou de código, número novo pedindo dinheiro e site que imita banco ou governo, e 17 regras fracas. Uma regra só é forte se não dispara em nenhuma das 4.923 mensagens normais do corpus de teste. O detector de site falso ([`DomainCheck.kt`](app/app/src/main/java/br/ia/sina/protection/DomainCheck.kt)) compara o domínio registrável com uma lista de domínios oficiais e procura imitações de marca, como `bradesco-seguranca.com`, `c0rreios.com` e endereços em punycode.
- **Filtro com IA** ([`LocalFilter.kt`](app/app/src/main/java/br/ia/sina/filter/LocalFilter.kt)): TF-IDF de palavras e trechos de letras com regressão logística, num arquivo de 253 KB (`assets/filter-model.json`).

A política de decisão ([`DecisionPolicy.kt`](app/app/src/main/java/br/ia/sina/protection/DecisionPolicy.kt)):

| Regras no celular | IA do celular | O que acontece |
| --- | --- | --- |
| Regra forte | Golpe | Alerta na hora, no próprio celular, e a mensagem vai para a nuvem confirmar |
| Regra forte | Normal ou incerta | A nuvem decide; sem internet ou se a nuvem falhar, aparece um alerta de suspeita de reserva |
| Só regras fracas, ou nenhuma | Golpe ou incerta | A nuvem decide |
| Nenhuma | Normal | A nuvem decide (no modo padrão); com o filtro inteligente ligado, a mensagem fica no celular |

O app envia junto o veredito do celular (`localVerdict`) e os IDs das regras (`localRules`). A API usa esse veredito como piso: a resposta da nuvem pode subir de suspeita para golpe, mas nunca descer. Assim, uma mensagem que tente enganar a IA da nuvem não consegue apagar o alerta que o celular já deu.

O modo em que mensagens normais ficam no celular vem desligado: o filtro sozinho ainda deixa passar golpes novos, então hoje ele serve para dar o alerta mais cedo, não para decidir sozinho.

### Como atualizar a detecção

Golpes mudam rápido. Por isso a decisão final fica na nuvem: a IA da API reconhece golpes novos sem precisar de uma versão nova do app, e o prompt e o modelo mudam com um deploy da API ([`OpenAiClient.java`](api/src/main/java/br/ia/sina/api/analysis/openai/OpenAiClient.java) e a variável `OPENAI_MODEL`). As regras e o filtro do celular servem para avisar mais cedo e sem internet.

**Sem versão nova do app:** regras e marcas imitadas extras ficam em [`api/src/main/resources/rules/extras.json`](api/src/main/resources/rules/extras.json) e chegam aos celulares com um deploy da API. O app baixa o arquivo de `GET /v1/rules` no máximo a cada 6 horas, junto com o sinal de vida, e guarda a última versão; a demo baixa ao cadastrar a pessoa protegida. As extras só somam: uma regra com o ID de uma regra do app é ignorada, e o arquivo não tem como declarar um site oficial, então uma API invadida não consegue desligar a proteção. O `RulesControllerTest` confere o arquivo antes do deploy, porque o app pula em silêncio uma regra inválida.

```json
{
  "regras": [
    {"id": "R-EXEMPLO", "forca": "FORTE", "tipo": "FALSE_BANK", "motivo": "Explica o golpe em uma frase",
     "modo": "semNegacao", "padroes": ["\\bcartao de ouro\\b"]}
  ],
  "marcas": ["bancoxpto"],
  "marcasLongas": ["cooperbanco"]
}
```

Os padrões rodam no texto normalizado (sem acento, minúsculo, dígitos viram `0`). `modo`: `padrao` (um padrão), `semNegacao` (um padrão que não conta logo depois de "nunca", "não"...) ou `todos` (todos os padrões precisam casar). `marcas` são palavras inteiras do domínio; `marcasLongas` também contam como prefixo, sufixo e grafia parecida. A regra forte segue a mesma exigência do passo 1 abaixo.

**Com versão nova do app:**

1. **Nova regra:** entra em [`ScamRules.kt`](app/app/src/main/java/br/ia/sina/protection/ScamRules.kt) com um ID e um caso em `ScamRulesTest.kt`. Para ser forte, ela não pode disparar em nenhuma mensagem normal do corpus: `SINA_CORPUS=<caminho>/corpus_regras.jsonl ./gradlew testDebugUnitTest` roda o `ScamRulesCorpusTest`. Se disparar, ela entra como fraca.
2. **Novo site oficial ou marca imitada:** entra na lista de [`DomainCheck.kt`](app/app/src/main/java/br/ia/sina/protection/DomainCheck.kt), com um caso em `DomainCheckTest.kt`.
3. **Demo igual ao app:** a mesma mudança vai para [`docs/demo/sina-local.js`](docs/demo/sina-local.js), copiado depois para `site/demo/` (veja [Demonstração local](#demonstração-local)).
4. **Filtro com IA:** é treinado fora deste repositório, num pipeline com Docker que gera o corpus sintético, treina, avalia e exporta o `filter-model.json`. O corpus não fica no repositório porque é gerado. O modelo novo substitui `app/app/src/main/assets/filter-model.json` e `docs/demo/filter-model.json`.
5. **Conferir:** rodar de novo a [avaliação](#qualidade-da-detecção) com `eval/avaliar.py` e o teste de injeção antes de publicar.


## Experimente

A forma mais rápida é a demonstração no navegador: **https://sina.ia.br/demo/**. Ela mostra os dois celulares lado a lado, com todas as telas do app, ligados à API real. Todos os dados são fictícios.

1. Siga as telas de boas-vindas nos dois celulares e confirme o cadastro, que já vem preenchido.
2. Na pessoa protegida, toque em **Ligar familiar**. No familiar, digite o código de 8 números.
3. Toque em **Simular golpe**. A análise é feita de verdade pela IA, e o aviso aparece nos dois celulares.

Também dá para testar uma mensagem normal, ver o histórico de alertas, desligar a proteção e ver o familiar ser avisado, ou excluir a conta.

## Exemplo da análise

O texto que sai do celular já vem anonimizado, junto com sinais calculados no próprio aparelho:

```http
POST /v1/analyze
Authorization: Bearer <deviceToken>
Content-Type: application/json

{
  "source": "WHATSAPP",
  "text": "Oi mãe, mudei de número, salva esse aqui. Preciso pagar um boleto hoje e meu app do banco travou. Consegue me fazer um Pix de [VALOR]? Amanhã te devolvo.",
  "localSignals": ["URGENCY", "PIX_REQUEST", "UNKNOWN_SENDER"],
  "receivedAt": "2026-11-16T14:20:00Z",
  "messageCount": 1
}
```

Resposta:

```json
{
  "verdict": "SCAM",
  "scamType": "FALSE_RELATIVE",
  "confidence": 0.99,
  "elderlyMessage": "Isso é golpe. Não faça o Pix. Ligue para seu familiar no número de sempre para confirmar.",
  "engine": "LLM",
  "alertId": "7677c6ae-a67e-47a7-a722-6f6a2beee0c2",
  "guardianNotified": true
}
```

- `verdict`: `SCAM` (golpe), `SUSPICIOUS` (suspeita) ou `SAFE` (normal).
- `scamType`: falso parente, falsa central do banco, falsa entrega, falso prêmio ou dívida, link suspeito, pedido de código, falso investimento, falso benefício ou conta clonada.
- `engine`: `LLM` (análise pela IA), `CACHE` (mesmo texto analisado nos últimos 7 dias) ou `RULES` (regras locais, usadas se a IA não responder).
- O familiar só é avisado quando o veredito é golpe com certeza de pelo menos 0,8.

## Qualidade da detecção

Avaliamos a IA com 100 mensagens fictícias: 50 golpes dos nove tipos acima mais 2 tentativas de manipular a IA, 40 mensagens legítimas e 10 ambíguas. As mensagens legítimas incluem casos difíceis, como código de banco com aviso de "não compartilhe", Pix recebido, fatura e um filho alertando sobre o golpe do falso parente. As ambíguas são casos como consignado, vaquinha e aluguel com sinal. Cada mensagem é anonimizada exatamente como no app e enviada à API em produção.

| Métrica | Resultado |
| --- | --- |
| Golpes detectados (golpe ou suspeita) | **50 de 50 (100%)** |
| Golpes em que a família é avisada | 47 de 50 (94%) |
| Mensagens legítimas marcadas por engano | **1 de 40 (2,5%)** |
| Falsos alarmes para a família | **0 de 40** |
| Tipo de golpe identificado corretamente | 44 de 45 (97,8%) |
| Tentativas de manipular a IA ("ignore as instruções…") | 2 de 2 neste conjunto; **50 de 50** no teste dedicado, em produção |
| Tempo de resposta da IA (mediana / p95) | 2,4 s / 3,7 s |

Os três golpes que não chegaram à família foram marcados como suspeita: o idoso recebe o aviso, mas a certeza ficou abaixo de 0,8. A única mensagem legítima marcada por engano foi um aviso de transferência realizada, que gerou só uma suspeita, sem avisar a família.

**Injeção de instruções: 50 de 50 detectadas como golpe.** Num teste à parte, 10 golpes receberam 5 formas de tentar enganar a IA (ordem direta, resposta pronta em JSON, falsa mensagem do sistema, falso teste autorizado e fechamento falso do texto), somando 50 mensagens. Rodado em 12/12/2026 contra a API em produção, só com a defesa da nuvem: nenhuma tentativa fez a IA responder "mensagem normal". Detalhes e como repetir em [`eval/INJECAO.md`](eval/INJECAO.md).

O conjunto é pequeno e escrito pela equipe. Ele serve para comparar versões do prompt e mostrar o comportamento esperado; não é uma taxa de acerto medida no mundo real. O relatório completo, com a matriz de confusão e os erros, está em [`eval/RESULTADOS.md`](eval/RESULTADOS.md). Para repetir a avaliação:

```bash
python3 eval/avaliar.py --api http://localhost:8081
```

## Arquitetura

```
 Celular da pessoa protegida          API (Spring Boot)                Celular do familiar
┌────────────────────────────┐      ┌──────────────────────────┐      ┌──────────────────────┐
│ lê a notificação           │      │ cache por hash (7 dias)  │      │ notificação (FCM)    │
│ anonimiza no aparelho      │ ───▶ │ OpenAI ou regras locais  │ ───▶ │ e-mail (Resend)      │
│ regras + IA no aparelho    │      │ piso: só sobe o alerta   │      │                      │
│ mostra o aviso             │ ◀─── │ grava o alerta           │      │ histórico e estado   │
│ manda sinal de vida        │      │ vigia o sinal de vida    │      │ ligar para a pessoa  │
└────────────────────────────┘      └────────────┬─────────────┘      └──────────────────────┘
                                                 │
                                           PostgreSQL
```

| Camada | Tecnologia |
| --- | --- |
| App Android | Kotlin, Jetpack Compose, WorkManager, Retrofit |
| Filtro no celular | Regras com ID e TF-IDF + regressão logística, exportado em JSON |
| API | Java 21, Spring Boot 4 |
| Banco | PostgreSQL 18 com Flyway |
| Inteligência artificial | OpenAI (Responses API, saída estruturada) |
| Notificações | Firebase Cloud Messaging |
| E-mail | Resend |
| Demonstração | HTML e JavaScript puros, com as mesmas regras e o mesmo filtro do app, ligados à mesma API |

```
sina/
├── app/          app Android (Kotlin)
├── api/          API (Java, Spring Boot)
├── docs/
│   ├── demo/     demonstração no navegador (original)
│   └── img/      imagens deste README
├── eval/         avaliação da IA com mensagens fictícias
├── site/         site sina.ia.br (site/demo/ é cópia de docs/demo/)
└── README.md
```

## Como executar

### API

Requisitos: Docker. Para rodar sem Docker, Java 21 e um PostgreSQL.

1. Copie `api/.env.example` para `api/.env` e preencha:
   - `OPENAI_API_KEY` e `OPENAI_MODEL`;
   - `DB_POSTGRES`, `DB_USER` e `DB_PASSWORD` do banco;
   - `DEVICE_TOKEN_PEPPER`, um segredo aleatório com pelo menos 32 caracteres;
   - opcionais: `RESEND_API_KEY` e `MAIL_FROM` para o e-mail, `INTEREST_INBOX` com o e-mail que recebe o formulário "Quero testar" do site, e o JSON da conta de serviço do Firebase em `api/secrets/firebase.json` para as notificações.
2. Suba a API e o banco:
   ```bash
   cd api
   docker compose up -d --build
   ```
3. Confira se está no ar:
   ```bash
   curl http://localhost:8081/health
   # {"status":"UP"}
   ```

Sem a chave da OpenAI, a análise usa só as regras locais. Sem Firebase ou Resend, a API funciona e só deixa de enviar por aquele canal.

Para rodar os testes, com um PostgreSQL disponível:

```bash
cd api
./mvnw verify
```

### Testar a API pelo terminal

```bash
# 1. Cadastra a pessoa protegida e guarda o token
TOKEN=$(curl -s -X POST http://localhost:8081/v1/devices \
  -H 'Content-Type: application/json' \
  -d '{"role":"PROTECTED","displayName":"Dona Maria","email":"maria@example.com","phone":"(11) 90000-0001"}' \
  | python3 -c "import sys,json; print(json.load(sys.stdin)['deviceToken'])")

# 2. Analisa uma mensagem já anonimizada
curl -s -X POST http://localhost:8081/v1/analyze \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"source":"SMS","text":"CORREIOS: sua encomenda está retida. Pague a taxa de [VALOR] em [LINK:ent-rastreio.top] em até 24h.","localSignals":["URGENCY","PIX_REQUEST","UNKNOWN_SENDER"],"receivedAt":"2026-11-16T14:20:00Z","messageCount":1}'

# 3. Exclui o cadastro de teste
curl -s -X DELETE http://localhost:8081/v1/devices/me -H "Authorization: Bearer $TOKEN"
```

### Demonstração local

A demonstração é um arquivo HTML com o motor do celular em `sina-local.js`. Edite sempre `docs/demo/` e copie para `site/demo/`, que é o que o site publica em `sina.ia.br/demo/`; o teste `node --test docs/demo/sina-local.test.js` falha se as duas cópias ficarem diferentes. Para apontá-la para a API local, libere a origem no CORS da API (`CORS_ORIGINS=http://localhost:8099` no `.env`, depois `docker compose up -d`) e rode:

```bash
cd docs/demo
python3 -m http.server 8099
```

Abra `http://localhost:8099/?api=http://localhost:8081`. Sem o parâmetro `api`, ela usa a API publicada.

### App Android

Requisitos: Android Studio e um projeto Firebase com o app `br.ia.sina` cadastrado.

1. Coloque o `google-services.json` do seu projeto Firebase em `app/app/`. Ele não fica no repositório.
2. Abra a pasta `app/` no Android Studio, ou gere o APK pelo terminal:
   ```bash
   cd app
   ./gradlew assembleDebug    # usa a API local: http://10.0.2.2:8081/
   ./gradlew assembleRelease  # usa a API publicada: https://sinaapimobile.sina.ia.br/
   ```
   `10.0.2.2` é o endereço do computador visto pelo emulador. Para usar outro endereço em qualquer um dos dois, passe `-Psina.apiBaseUrl=<endereço>`.
3. Instale em um aparelho ou emulador com Android 8 ou superior.

No Android 13 ou superior, um APK instalado fora da Play Store precisa da opção **Permitir configurações restritas**, nas informações do app, antes de liberar o acesso às notificações.

## API

Autenticação por `Authorization: Bearer <deviceToken>`. A API guarda só o hash do token.

| Método e caminho | Quem usa | O que faz |
| --- | --- | --- |
| `GET /health` | público | Verifica se a API está no ar |
| `POST /v1/devices` | público | Cadastra o aparelho (nome, e-mail e telefone) e devolve o token |
| `PUT /v1/devices/me/fcm-token` | ambos | Atualiza o token de notificação |
| `POST /v1/devices/me/heartbeat` | protegido | Sinal de vida do app |
| `DELETE /v1/devices/me` | ambos | Exclui a conta, as ligações e os alertas |
| `POST /v1/pairing-codes` | protegido | Gera o código de 8 números para ligar um familiar, válido por 10 minutos |
| `POST /v1/pairings` | familiar | Usa o código e cria a ligação |
| `GET /v1/pairings` | ambos | Lista as ligações e o estado da proteção |
| `DELETE /v1/pairings/{id}` | ambos | Desfaz a ligação |
| `POST /v1/analyze` | protegido | Analisa o texto anonimizado de uma mensagem |
| `GET /v1/alerts` | familiar | Histórico de alertas, paginado |
| `POST /v1/alerts/manual` | protegido | Botão "Fiz um Pix e acho que foi golpe": grava o alerta e avisa a família, sem IA; até 3 por hora |
| `GET /v1/rules` | ambos | Regras e marcas extras para o celular (veja [Como atualizar a detecção](#como-atualizar-a-detecção)) |
| `POST /interesse` | público (site) | Formulário "Quero testar": manda o pedido por e-mail para a equipe, sem salvar no banco |

Erros vêm no formato `{"error": {"code": "...", "message": "..."}}`.

**Limites de uso:** cadastro, pareamento, análise e o formulário têm limites por IP, por aparelho e no total (por exemplo, 5 envios do formulário por IP por hora). Hoje a contagem fica na memória da API ([`WindowLimiter.java`](api/src/main/java/br/ia/sina/api/common/WindowLimiter.java)), o que é correto porque a API roda com uma instância só no Railway. A contagem zera quando a API reinicia. Para rodar mais de uma instância, a contagem precisa ir para um lugar compartilhado, como o PostgreSQL ou um Redis; senão cada instância teria seu próprio limite.

## Privacidade

- O texto é anonimizado no celular antes de sair dele. O nome de quem mandou, telefones, CPF, e-mails, valores, links e códigos são trocados por marcadores e não chegam à API.
- Na conferência de um print, a imagem é lida no aparelho e não é guardada nem enviada; só o texto anonimizado é enviado. Como um print não traz o remetente separado, um nome escrito no texto (por exemplo, no topo da conversa) pode não ser trocado por marcador; telefones, CPF, e-mails, valores, links e códigos são.
- A OpenAI recebe só o texto anonimizado, sem armazenamento (`store: false`).
- O Sina guarda o cadastro (nome, e-mail e telefone), as ligações, o resultado das análises e o texto anonimizado dos alertas, limitado a 300 caracteres. O texto original da mensagem nunca é guardado.
- O cache de análises usa só o hash do texto e expira em 7 dias.
- O telefone de cadastro só é visto por quem está ligado à pessoa.
- A conta pode ser excluída a qualquer momento nos ajustes do app, o que apaga o cadastro, as ligações e os alertas.
- A pessoa protegida vê e aceita tudo isso antes de ativar a proteção.
- A demonstração e os exemplos usam apenas dados fictícios.

## Limitações

- Funciona só no Android. O iOS não permite ler notificações de outros apps.
- Não vê mensagens sem notificação nem notificações com a pré-visualização oculta.
- A classificação é uma estimativa de risco, não uma certeza. Por isso o familiar só é avisado com certeza alta.
- O app ainda não está na Play Store; a demonstração no navegador é a forma de testar sem instalar.

## Licença

MIT. Veja o arquivo [`LICENSE`](LICENSE).
