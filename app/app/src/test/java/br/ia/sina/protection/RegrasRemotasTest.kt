package br.ia.sina.protection

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasRemotasTest {
    @After
    fun limpa() {
        RegrasRemotas.aplicar("{}")
    }

    private fun ids(texto: String) = ScamRules.avaliar(texto).map { it.id }.toSet()

    @Test
    fun regraBaixadaSomaAsDoApp() {
        assertTrue(RegrasRemotas.aplicar("""
            {"regras": [
              {"id": "R-GOLPE-NOVO", "forca": "FORTE", "tipo": "FALSE_BANK", "motivo": "Teste", "modo": "semNegacao", "padroes": ["\\bcartao de ouro\\b"]},
              {"id": "F-OUTRO", "forca": "FRACA", "tipo": "OTHER", "motivo": "Teste", "modo": "todos", "padroes": ["\\bvaca\\b", "\\bamarela\\b"]}
            ]}
        """.trimIndent()))

        assertTrue("R-GOLPE-NOVO" in ids("Seu Cartão de Ouro foi liberado, confirme agora"))
        assertFalse("R-GOLPE-NOVO" in ids("Nunca peça o cartao de ouro por mensagem"))
        assertTrue("F-OUTRO" in ids("a vaca amarela"))
        assertFalse("F-OUTRO" in ids("a vaca preta"))
        assertTrue("R-CONTA-SEGURA" in ids("Transfira seu saldo para a conta segura agora"))
    }

    @Test
    fun naoSubstituiRegraDoAppNemAceitaRegraInvalida() {
        assertTrue(RegrasRemotas.aplicar("""
            {"regras": [
              {"id": "R-CONTA-SEGURA", "forca": "FRACA", "tipo": "OTHER", "motivo": "Troca", "modo": "padrao", "padroes": ["nunca casa isto"]},
              {"id": "R-QUEBRADA", "forca": "FORTE", "tipo": "OTHER", "motivo": "x", "modo": "padrao", "padroes": ["(sem fechar"]},
              {"id": "R-MODO", "forca": "FORTE", "tipo": "OTHER", "motivo": "x", "modo": "outro", "padroes": ["a"]},
              {"id": "R-FORCA", "forca": "MEDIA", "tipo": "OTHER", "motivo": "x", "modo": "padrao", "padroes": ["a"]},
              {"id": "R-OK", "forca": "FRACA", "tipo": "OTHER", "motivo": "x", "modo": "padrao", "padroes": ["\\bok\\b"]}
            ]}
        """.trimIndent()))

        assertEquals(listOf("R-OK"), ScamRules.extras.map { it.id })
        val conta = ScamRules.avaliar("Transfira seu saldo para a conta segura agora").single { it.id == "R-CONTA-SEGURA" }
        assertEquals(ScamRules.Forca.FORTE, conta.forca)
    }

    @Test
    fun marcaBaixadaViraImitacaoMasNuncaOficial() {
        assertEquals(DomainCheck.Resultado.DESCONHECIDO, DomainCheck.avaliar("bancoxpto-seguro.com"))
        assertTrue(RegrasRemotas.aplicar("""{"marcas": ["bancoxpto", "X Y"], "marcasLongas": ["cooperbanco"]}"""))

        assertEquals(DomainCheck.Resultado.IMITACAO, DomainCheck.avaliar("bancoxpto-seguro.com"))
        assertEquals(DomainCheck.Resultado.IMITACAO, DomainCheck.avaliar("cooperbancco.net"))
        assertEquals(DomainCheck.Resultado.OFICIAL, DomainCheck.avaliar("banco.bradesco.com.br"))
    }

    @Test
    fun jsonInvalidoNaoMudaNada() {
        RegrasRemotas.aplicar("""{"marcas": ["bancoxpto"]}""")
        assertFalse(RegrasRemotas.aplicar("isto não é json"))
        assertEquals(DomainCheck.Resultado.IMITACAO, DomainCheck.avaliar("bancoxpto-seguro.com"))
    }
}
