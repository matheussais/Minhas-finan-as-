package com.financas.app.core;

import static org.junit.Assert.assertEquals;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

/** Testes do leitor de notificações. Rode com: gradlew test */
public class NotificationParserTest {

    private static void check(String title, String text, String expect) {
        ParsedTransaction p = NotificationParser.parse(title, text);
        String got = p == null ? "null" : p + " | " + Categorizer.categorize(p, Collections.emptyMap());
        assertEquals(title + " / " + text, expect, got);
    }

    @Test
    public void exemplosDeBancos() {
        check("C6 Bank", "Compra no crédito aprovada no valor de 2 reais em mercado simpatia.",
                "-R$ 2,00 | Crédito | Mercado Simpatia | Mercado");
        check("C6 Bank", "Compra no crédito aprovada: R$ 2,00 em MERCADO SIMPATIA, cartão final 1234.",
                "-R$ 2,00 | Crédito | Mercado Simpatia | Mercado");
        check("Compra aprovada", "Compra de R$ 25,90 APROVADA em IFOOD *IFOOD para o cartão com final 1234.",
                "-R$ 25,90 | Cartão | Ifood Ifood | Alimentação");
        check("Itaú", "Compra aprovada no seu cartão final 1234 de R$ 1.250,00 em 01/12 às 10:00 em POSTO SHELL.",
                "-R$ 1.250,00 | Cartão | Posto Shell | Transporte");
        check("Inter", "Compra no débito aprovada no valor de R$ 10,00 no estabelecimento PADARIA PAO QUENTE",
                "-R$ 10,00 | Débito | Padaria Pao Quente | Alimentação");
        check("Pix recebido", "Você recebeu um Pix de R$ 50,00 de JOAO DA SILVA.",
                "+R$ 50,00 | Pix recebido | Joao Da Silva | Entradas");
        check("Pix enviado", "Pix de R$ 30,00 enviado para Maria Souza com sucesso.",
                "-R$ 30,00 | Pix enviado | Maria Souza | Pix e transferências");
        check("Nubank", "Você fez um Pix de R$ 120,00 para Drogaria São Paulo.",
                "-R$ 120,00 | Pix enviado | Drogaria São Paulo | Saúde");
        check("Transferência recebida", "Você recebeu uma transferência de R$ 1.500,00 de EMPRESA LTDA",
                "+R$ 1.500,00 | Transferência recebida | Empresa Ltda | Entradas");
        check("Compra no débito", "Compra de R$ 89,90 no débito em MERCADOLIVRE*LOJA aprovada",
                "-R$ 89,90 | Débito | Mercadolivre Loja | Compras");
        check("C6 Bank", "Compra no crédito recusada: R$ 50,00 em LOJA X", "null");
        check("Nubank", "Sua fatura fechou! Valor: R$ 300,00", "null");
        check("Oferta", "Empréstimo pré-aprovado de R$ 5.000,00 para você!", "null");
        check("Netflix", "Compra aprovada R$ 39,90 NETFLIX.COM", "-R$ 39,90 | Cartão | Netflix | Lazer e assinaturas");
        check("Bradesco", "Pagamento de boleto realizado: R$ 150,00 para ENEL DISTRIBUICAO",
                "-R$ 150,00 | Pagamento | Enel Distribuicao | Casa e contas");
        check("Uber", "Compra aprovada de R$ 18,40 em UBER *TRIP", "-R$ 18,40 | Cartão | Uber Trip | Transporte");
        check("Inter", "Pix enviado. R$ 45,00", "-R$ 45,00 | Pix enviado |  | Pix e transferências");
        check("C6 Bank", "Seu código de segurança é 123456", "null");
        check("Mercado Pago", "Você recebeu R$ 200,00 de Carlos Lima", "+R$ 200,00 | Entrada | Carlos Lima | Entradas");
    }

    @Test
    public void regraAprendida() {
        ParsedTransaction p = NotificationParser.parse("C6", "Compra no crédito aprovada: R$ 5,00 em LOJA DO ZE");
        Map<String, String> learned = new HashMap<>();
        learned.put(TextUtil.merchantKey("Loja Do Ze"), "Mercado");
        assertEquals("Mercado", Categorizer.categorize(p, learned));
    }

    @Test
    public void valores() {
        assertEquals(123456, TextUtil.parseMoney("1.234,56"));
        assertEquals(200, TextUtil.parseMoney("2"));
        assertEquals(1050, TextUtil.parseMoney("10.50"));
        assertEquals("R$ 1.234,56", TextUtil.money(123456));
    }
}
