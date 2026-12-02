package com.financas.app.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.financas.app.core.Categorizer;
import com.financas.app.data.Db;

/** Botão "✓ Categoria" da notificação: confirma a sugestão sem abrir o app. */
public class CategoryActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        long id = intent.getLongExtra(AskCategory.EXTRA_TX, -1);
        if (AskCategory.ACTION_DISCARD.equals(intent.getAction())) {
            Db.get(c).discardTx(id);
            AskCategory.cancel(c, id);
            return;
        }
        if (!AskCategory.ACTION_CONFIRM.equals(intent.getAction())) return;
        String category = intent.getStringExtra(AskCategory.EXTRA_CATEGORY);
        Db db = Db.get(c);
        Db.Tx t = db.getTx(id);
        if (t != null && category != null) {
            db.changeCategory(t, category);
            if (Categorizer.INVESTIMENTO.equals(category) && db.itemForTx(t.id) == null) {
                db.addItem(AskCategory.defaultItemName(t), t.amount, t.ts, t.id);
            }
        }
        AskCategory.cancel(c, id);
    }
}
