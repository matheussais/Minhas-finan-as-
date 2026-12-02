package com.financas.app.core;

/** Resultado da leitura de uma notificação de banco. */
public class ParsedTransaction {
    /** Gasto (saída de dinheiro) ou entrada. */
    public final boolean income;
    public final long amountCents;
    /** Ex.: "Crédito", "Débito", "Pix enviado", "Pix recebido". */
    public final String type;
    /** Estabelecimento ou pessoa; pode ser vazio. */
    public final String merchant;

    public ParsedTransaction(boolean income, long amountCents, String type, String merchant) {
        this.income = income;
        this.amountCents = amountCents;
        this.type = type;
        this.merchant = merchant == null ? "" : merchant;
    }

    @Override
    public String toString() {
        return (income ? "+" : "-") + TextUtil.money(amountCents) + " | " + type + " | " + merchant;
    }
}
