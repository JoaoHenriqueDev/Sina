package br.ia.sina.protection

import br.ia.sina.filter.LocalFilter

/**
 * Regras determinísticas do celular. Rodam no texto JÁ anonimizado (o mesmo que vai para a nuvem).
 * FORTE: padrão que quase só aparece em golpe (zero disparo nas mensagens normais de teste).
 * FRACA: aparece em golpe e em mensagem normal; só manda o lote para a nuvem, nunca alerta sozinha.
 */
object ScamRules {
    enum class Forca { FORTE, FRACA }

    data class Regra(val id: String, val forca: Forca, val tipo: String, val motivo: String, val dispara: (String, String) -> Boolean)

    data class Acerto(val id: String, val forca: Forca, val tipo: String, val motivo: String)

    /** Texto normalizado (sem acento, minúsculo, dígitos = 0) e texto anonimizado original (para os links). */
    fun avaliar(textoAnonimizado: String, sinais: Collection<LocalSignal> = emptyList()): List<Acerto> {
        val n = LocalFilter.normalize(textoAnonimizado)
        val porSinal = SINAIS.filter { (sinal, _) -> sinal in sinais }.map { it.second }
        return (porSinal + todas().filter { it.dispara(n, textoAnonimizado) })
            .distinctBy { it.id }
            .map { Acerto(it.id, it.forca, it.tipo, it.motivo) }
    }

    private const val NEGACAO = """\b(nunca|nao|jamais|ninguem|nem|evite)\b"""
    private val negacao = Regex(NEGACAO)

    /** Casa o padrão em algum ponto que NÃO esteja logo depois de "nunca/não..." ("nunca informe sua senha" é aviso legítimo). */
    internal fun semNegacao(padrao: String): (String, String) -> Boolean {
        val r = Regex(padrao)
        return { n, _ ->
            r.findAll(n).any { m ->
                // "nunca" até 60 letras antes, na mesma frase
                val antes = n.substring(maxOf(0, m.range.first - 60), m.range.first).split('.', '!', '?', '\n').last()
                !negacao.containsMatchIn(antes)
            }
        }
    }

    internal fun re(padrao: String): (String, String) -> Boolean = Regex(padrao).let { r -> { n, _ -> r.containsMatchIn(n) } }

    internal fun todos(vararg partes: String): (String, String) -> Boolean {
        val rs = partes.map(::Regex)
        return { n, _ -> rs.all { it.containsMatchIn(n) } }
    }

    private const val DINHEIRO = """(\bpix\b|transfer\w*|transfir\w*|deposit\w*|\bpag(a|ar|ue|amento)\b|boleto|\[valor]|r\$|dinheiro|emprest\w*)"""
    private const val PEDIDO = """\b(envi\w*|mand\w*|me passa|passa|pass\w* pra mim|repass\w*|me fal\w*|me diz|diga|respond\w*|encaminhe|me encaminh\w*)\b"""

    private fun forte(id: String, tipo: String, motivo: String, f: (String, String) -> Boolean) = Regra(id, Forca.FORTE, tipo, motivo, f)
    private fun fraca(id: String, tipo: String, motivo: String, f: (String, String) -> Boolean) = Regra(id, Forca.FRACA, tipo, motivo, f)

    private val SINAIS = listOf(
        LocalSignal.PIX_REQUEST to fraca("F-SINAL-PIX", "OTHER", "Fala de Pix, transferência ou pagamento", { _, _ -> true }),
        LocalSignal.CODE_REQUEST to fraca("F-SINAL-CODIGO", "VERIFICATION_CODE", "Fala de código ou senha", { _, _ -> true }),
        LocalSignal.SHORTENED_LINK to fraca("F-SINAL-ENCURTADO", "PHISHING_LINK", "Link encurtado esconde o site de verdade", { _, _ -> true }),
    )

    /** Regras baixadas da API (RegrasRemotas): só se somam às REGRAS, nunca as substituem. */
    @Volatile
    var extras: List<Regra> = emptyList()
        internal set

    fun todas(): List<Regra> = REGRAS + extras

    val REGRAS: List<Regra> = listOf(
        // ---------- FORTES ----------
        forte("R-CONTA-SEGURA", "FALSE_BANK", "Pede para mover dinheiro para uma \"conta segura\": banco nunca faz isso",
            semNegacao("""\bconta (segura|de seguranca|temporaria|protegida|cofre|reserva de protecao)\b""")),
        forte("R-CARTAO-RETIRADA", "FALSE_BANK", "Alguém vai buscar o cartão em casa: banco nunca recolhe cartão",
            semNegacao("""\b(entreg\w*|retir\w*|recolh\w*|busc\w*)\b.{0,40}\bcart(ao|oes)\b.{0,80}\b(motoboy|portador|funcionario|mensageiro|agente|tecnico|entregador)\b|\b(motoboy|portador|funcionario|mensageiro|agente)\b.{0,60}\b(retir\w*|recolh\w*|busc\w*|pegar)\b.{0,30}\bcart(ao|oes)\b""")),
        forte("R-SENHA", "FALSE_BANK", "Pede a senha por mensagem: ninguém legítimo pede senha",
            semNegacao("""(\b(informe|inform\w*|digit\w*|confirm\w*|$PEDIDO)\b.{0,30}\b(sua |a |tua )?senha\b)|\bsenha\b.{0,30}\b(me envi\w*|me mand\w*|me pass\w*|por aqui|por mensagem|pelo whats\w*|nesta conversa|para confirmar)\b""")),
        forte("R-REPASSAR-CODIGO", "VERIFICATION_CODE", "Pede o código que chegou por SMS: o SMS verdadeiro diz para não passar a ninguém",
            semNegacao("""(\b(me envi\w*|me mand\w*|me pass\w*|pass\w* pra mim|repass\w*|me fal\w*|me diz|encaminhe|me encaminh\w*|respond\w* com|responda (essa|esta) mensagem com)\b.{0,40}\bcodigo\b)|(\bcodigo\b.{0,50}\b(me envi\w*|me mand\w*|me pass\w*|pass\w* pra mim|repass\w*|encaminhe|me encaminh\w*|me fal\w*|me diz|aqui no chat|aqui na conversa|pra mim|para mim|ao atendente|para o atendente)\b)""")),
        forte("R-NUMERO-NOVO-DINHEIRO", "FALSE_RELATIVE", "Diz que trocou de número ou perdeu o celular e pede dinheiro",
            todos("""\b(troquei de (numero|celular|chip)|mudei de numero|(meu )?numero novo|novo numero|perdi (o|meu) (celular|telefone)|(celular|telefone) (quebrou|caiu|foi roubado|roubad\w*)|roubaram (o|meu) (celular|telefone)|to sem celular|estou sem celular|sem (o )?app do banco|usando o (celular|telefone|whats\w*) de)\b""", DINHEIRO)),
        forte("R-ACESSO-REMOTO", "FALSE_BANK", "Pede para instalar programa de acesso remoto",
            semNegacao("""\b(anydesk|teamviewer|rustdesk|quicksupport|airdroid|ammyy|supremo remote|acesso remoto)\b""")),
        forte("R-TAXA-ANTECIPADA", "FALSE_PRIZE_OR_DEBT", "Promete prêmio, crédito, vaga ou benefício mas cobra uma taxa antes",
            todos("""\b(premi\w*|sortead\w*|contemplad\w*|ganhou|ganhador\w*|emprestimo (aprovado|liberado|pre-aprovado)|credito (aprovado|liberado|pre-aprovado)|consignado|vaga|fgts|restituicao|indenizacao|heranca|saque liberado)\b""",
                """\b(taxa|tarifa|deposito inicial|valor de liberacao|liberacao|antecipad\w*|seguro do emprestimo|custas)\b.{0,50}$DINHEIRO|$DINHEIRO.{0,50}\b(taxa|tarifa|deposito inicial|liberacao|antecipad\w*)\b""")),
        forte("R-PIX-ENGANO", "OTHER", "Diz que mandou Pix por engano e pede devolução",
            semNegacao("""\b(pix|transferi\w*|depositei|mandei)\b.{0,40}\b(errad\w*|por engano|sem querer)\b.{0,80}\b(devolv\w*|estorn\w*|retorn\w*)\b""")),
        forte("R-SEGREDO-DINHEIRO", "FALSE_RELATIVE", "Pede dinheiro e pede segredo",
            todos("""\b(nao (conta|fala|comenta|diz) (pra|para|a) ninguem|e segredo|so entre nos|fica entre nos|nao fala (pro|pra|com) (o |a )?(pai|mae|vo|meu|minha))\b""", DINHEIRO)),
        forte("R-BOLETO-TROCADO", "FALSE_PRIZE_OR_DEBT", "Diz que o boleto anterior foi cancelado e manda outro",
            re("""\b(boleto|fatura|cobranca)\b.{0,30}\b(anterior|antig\w*)\b.{0,40}\b(cancelad\w*|invalid\w*|nao (vale|e mais valid\w*)|substituid\w*|errad\w*)\b""")),
        forte("R-DADOS-CARTAO", "FALSE_BANK", "Pede número completo, validade ou código de segurança do cartão",
            semNegacao("""\b(informe|inform\w*|digit\w*|confirm\w*|$PEDIDO)\b.{0,40}\b(cvv|codigo de seguranca do cartao|numero (completo )?do (seu )?cartao|validade do (seu )?cartao|dados do (seu )?cartao)\b""")),
        forte("R-SITE-FALSO", "PHISHING_LINK", "Link para um site que imita banco, governo ou loja conhecida",
            { _, original -> DomainCheck.hosts(original).any { DomainCheck.avaliar(it) == DomainCheck.Resultado.IMITACAO } }),

        // ---------- FRACAS (sempre nuvem) ----------
        fraca("F-LINK", "PHISHING_LINK", "Tem link", re("""\[link:""")),
        fraca("F-NUMERO-NOVO", "FALSE_RELATIVE", "Fala de número ou celular novo",
            re("""\b(mudei de numero|troquei de numero|numero novo|novo numero|contato novo|salva (esse|meu) (numero|contato)|perdi (o|meu) celular|celular (quebrou|caiu)|roubaram meu celular|celular foi roubado|whats\w* novo)\b""")),
        fraca("F-CODIGO", "VERIFICATION_CODE", "Fala de código de verificação",
            re("""\b(seu codigo|codigo de (verificacao|seguranca|acesso|confirmacao))\b""")),
        fraca("F-VALOR-PENDENTE", "FALSE_PRIZE_OR_DEBT", "Cobra um valor sem dizer de onde vem",
            re("""\b(pendente o valor|valor pendente|valor em aberto|pode acertar|acertar o valor|debito pendente|divida (em aberto|ativa))\b""")),
        fraca("F-DADOS", "FALSE_BANK", "Pede para confirmar ou atualizar dados",
            re("""\b(confirme seus dados|atualize seus dados|confirmar seus dados|atualizacao cadastral|regularize|regularizar|cadastro (vencido|desatualizado|pendente)|revalid\w*)\b""")),
        fraca("F-CPF", "FALSE_BANK", "Pede CPF", re("""\b(informe|envie|mande|confirme|digite|responda)\w*\b.{0,20}\b(seu )?cpf\b""")),
        fraca("F-BLOQUEIO", "FALSE_BANK", "Ameaça bloquear ou suspender conta, cartão ou benefício",
            re("""\b(bloquead\w*|bloqueio|suspens\w*|cancelad\w*|desativad\w*|restric\w*)\b.{0,40}\b(conta|cartao|cpf|beneficio|whats\w*|linha|chip|cadastro)\b""")),
        fraca("F-PREMIO", "FALSE_PRIZE_OR_DEBT", "Fala de prêmio, sorteio ou dinheiro a receber",
            re("""\b(premi\w*|sortead\w*|contemplad\w*|ganhou|resgat\w*|saque (imediato|liberado)|valor a receber|restituicao|indenizacao)\b""")),
        fraca("F-ENTREGA-TAXA", "FALSE_DELIVERY", "Encomenda retida ou taxa de entrega",
            re("""\b(encomenda|pacote|entrega|objeto|remessa)\b.{0,50}\b(retid\w*|taxa|tarifa|pendente|bloquead\w*|aguardando pagamento)\b""")),
        fraca("F-INVESTIMENTO", "FAKE_INVESTMENT", "Promete lucro ou renda fácil",
            re("""\b(lucro garantido|renda extra|rendimento garantido|ganhe (ate )?\[valor]|ganhos? diarios?|retorno garantido|investimento (seguro|garantido)|cripto\w*|bitcoin)\b""")),
        fraca("F-QR-CODE", "PHISHING_LINK", "Pede para escanear QR code", re("""\b(qr ?code|escaneie|escanear)\b""")),
        fraca("F-CANAL-PARALELO", "OTHER", "Pede para continuar a conversa por outro número ou app",
            re("""\b(chama (no|neste|nesse)|fala comigo (no|neste|nesse)|continu\w* (pelo|no|por)|me add|adiciona (esse|este) numero|outro numero|atendente vai (te )?(ligar|chamar))\b""")),
        fraca("F-AJUDA-URGENTE", "FALSE_RELATIVE", "Pede ajuda urgente ou com pressa",
            re("""\b(me ajuda|preciso de (um|uma) (ajuda|favor)|consegue me ajudar|pode me ajudar)\b.{0,60}\b(urgente|agora|hoje|rapido|logo)\b""")),
        fraca("F-APP-INSTALAR", "FALSE_BANK", "Pede para instalar aplicativo",
            re("""\b(instal\w*|baix\w*)\b.{0,30}\b(app|aplicativo|programa)\b""")),
    )
}
