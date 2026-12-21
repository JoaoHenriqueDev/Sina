package br.ia.sina.protection

import java.text.Normalizer

/**
 * Domínios dos links (o Anonymizer guarda só o host: [LINK:host]).
 * OFICIAL: domínio registrável inteiro está na lista (gov.br e afins: qualquer subdomínio).
 * IMITACAO: não é oficial, mas carrega o nome de uma marca, grafia quase igual ou punycode.
 * A lista oficial nunca dispensa análise: só evita alarme falso de imitação.
 */
object DomainCheck {
    enum class Resultado { OFICIAL, IMITACAO, DESCONHECIDO }

    // shortcut: lista curta de sufixos (não é a Public Suffix List inteira), cobre .br e os genéricos comuns em golpe.
    private val SUFIXOS_DUPLOS = setOf(
        "com.br", "net.br", "org.br", "gov.br", "edu.br", "jus.br", "leg.br", "mil.br", "mp.br", "def.br", "app.br",
        "art.br", "blog.br", "eco.br", "emp.br", "ind.br", "inf.br", "log.br", "tec.br", "srv.br", "com.co", "co.uk",
    )

    /** Hospedagem compartilhada: cada cliente é um "domínio" próprio, então nunca vira oficial. */
    private val HOSPEDAGEM = setOf(
        "blogspot.com", "wixsite.com", "wix.com", "github.io", "vercel.app", "netlify.app", "web.app", "firebaseapp.com",
        "herokuapp.com", "glitch.me", "weebly.com", "wordpress.com", "000webhostapp.com", "pages.dev", "workers.dev",
        "onrender.com", "repl.co", "sites.google.com", "carrd.co", "linktr.ee", "squarespace.com", "webnode.page",
    )

    /** Órgãos públicos: só o governo registra nesses sufixos. */
    private val SUFIXOS_OFICIAIS = setOf("gov.br", "jus.br", "leg.br", "mil.br", "mp.br", "def.br")

    private val OFICIAIS = setOf(
        "bb.com.br", "bancodobrasil.com.br", "caixa.gov.br", "itau.com.br", "itau.com", "bradesco.com.br",
        "santander.com.br", "nubank.com.br", "nu.com.br", "bancointer.com.br", "inter.co", "c6bank.com.br",
        "sicredi.com.br", "sicoob.com.br", "banrisul.com.br", "bancopan.com.br", "original.com.br", "neon.com.br",
        "picpay.com", "mercadopago.com.br", "mercadolivre.com.br", "mercadolibre.com", "pagbank.com.br",
        "pagseguro.com.br", "pagseguro.uol.com.br", "correios.com.br", "magazineluiza.com.br", "magalu.com",
        "americanas.com.br", "casasbahia.com.br", "shopee.com.br", "shp.ee", "amazon.com.br", "amazon.com",
        "netflix.com", "whatsapp.com", "wa.me", "serasa.com.br", "serasaexperian.com.br", "vivo.com.br",
        "claro.com.br", "tim.com.br", "oi.com.br", "ifood.com.br", "uber.com", "99app.com", "google.com",
        "apple.com", "microsoft.com", "detran.sp.gov.br", "sabesp.com.br", "enel.com.br", "cpfl.com.br",
    )

    /** Marcas que golpistas imitam, comparadas como palavra inteira do domínio (gov-br.online, caixa-seguro.com). */
    private val MARCAS = setOf(
        "bradesco", "itau", "santander", "caixa", "nubank", "bancodobrasil", "correios", "mercadolivre",
        "mercadopago", "picpay", "pagbank", "pagseguro", "sicredi", "sicoob", "c6bank", "bancointer", "banrisul",
        "serasa", "detran", "receita", "inss", "govbr", "gov", "magalu", "magazineluiza", "americanas", "shopee",
        "amazon", "netflix", "whatsapp", "ifood", "sabesp", "enel", "cpfl", "vivo", "claro",
    )

    /** Marcas longas e sem sentido comum: também contam como prefixo/sufixo (bradescoseguro) e grafia parecida (bradescco). */
    private val MARCAS_LONGAS = setOf(
        "bradesco", "santander", "nubank", "bancodobrasil", "correios", "mercadolivre", "mercadopago", "picpay",
        "pagbank", "pagseguro", "sicredi", "sicoob", "c6bank", "bancointer", "banrisul", "magazineluiza",
        "americanas", "shopee", "netflix", "whatsapp", "sabesp",
    )

    /** Marcas baixadas da API (RegrasRemotas): só podem marcar mais sites como imitação, nunca como oficiais. */
    @Volatile
    internal var marcasExtras: Set<String> = emptySet()

    @Volatile
    internal var marcasLongasExtras: Set<String> = emptySet()

    private val LINK = Regex("""\[LINK:([^\]\s]+)]""")

    fun hosts(textoAnonimizado: String): List<String> = LINK.findAll(textoAnonimizado).map { it.groupValues[1].lowercase() }.toList()

    fun registravel(host: String): String {
        val partes = host.lowercase().trimEnd('.').removePrefix("www.").split('.').filter { it.isNotEmpty() }
        if (partes.size <= 2) return partes.joinToString(".")
        val ultimas2 = partes.takeLast(2).joinToString(".")
        val ultimas3 = partes.takeLast(3).joinToString(".")
        return when {
            ultimas2 in SUFIXOS_DUPLOS || ultimas2 in HOSPEDAGEM -> partes.takeLast(3).joinToString(".")
            ultimas3 in HOSPEDAGEM -> partes.takeLast(4).joinToString(".")
            else -> ultimas2
        }
    }

    fun avaliar(host: String): Resultado {
        val h = host.lowercase().trimEnd('.').removePrefix("www.")
        val reg = registravel(h)
        val sufixo = reg.substringAfter('.')
        if (reg in OFICIAIS || sufixo in SUFIXOS_OFICIAIS || reg in SUFIXOS_OFICIAIS) return Resultado.OFICIAL
        if (h.split('.').any { it.startsWith("xn--") }) return Resultado.IMITACAO
        // Todas as partes do host contam: "bradesco.com.br.atualiza.xyz" imita o Bradesco.
        val rotulos = h.split('.').dropLast(1)
        return if (rotulos.any { imitaMarca(it) }) Resultado.IMITACAO else Resultado.DESCONHECIDO
    }

    private fun imitaMarca(rotulo: String): Boolean {
        val limpo = desfazTroca(rotulo)
        val palavras = limpo.split('-', '_').filter { it.isNotEmpty() } + limpo.replace("-", "").replace("_", "")
        return palavras.any { p ->
            p in MARCAS || p in marcasExtras || (MARCAS_LONGAS + marcasLongasExtras).any { m ->
                p.startsWith(m) || p.endsWith(m) ||
                    // só troca/inserção de letra (mesmo tamanho ou +1): "correio" (sem s) é palavra comum, não imitação
                    (p.length in m.length..m.length + 1 && distancia(p, m) <= if (m.length >= 9) 2 else 1)
            }
        }
    }

    /** Troca de letra por número ou símbolo parecido: c0rreios, 1tau, bradesc0, rn→m. */
    private fun desfazTroca(s: String): String {
        val semAcento = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        return semAcento.lowercase()
            .replace('0', 'o').replace('1', 'i').replace('3', 'e').replace('4', 'a').replace('5', 's')
            .replace('7', 't').replace('@', 'a').replace("rn", "m").replace("vv", "w")
    }

    /** Damerau-Levenshtein restrita (troca de letras vizinhas conta como 1). */
    internal fun distancia(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val custo = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + custo)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }
}
