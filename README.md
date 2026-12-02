# Minhas Finanças (Android)

App que lê as notificações dos bancos (C6, Nubank, Inter, Itaú, Bradesco, Santander, BB, Caixa, PicPay, Mercado Pago e outros, além de SMS), identifica compras no crédito/débito, Pix e transferências, e organiza tudo por categoria junto com seus custos fixos.

Exemplo: `Compra no crédito aprovada no valor de 2 reais em mercado simpatia` → **Gasto de R$ 2,00 · Crédito · Mercado Simpatia · Mercado**

## Instalar (só na primeira vez)
1. Na página do repositório, abra **Releases** (lado direito) e baixe o **MinhasFinancas.apk** da versão mais nova.
2. Abra o arquivo no celular e permita "instalar apps desconhecidos".
3. Abra o app e toque em **Ativar** → ligue **Minhas Finanças** na lista de acesso a notificações.
4. Se aparecer **"Configuração restrita"** (Android 13+): Configurações › Apps › Minhas Finanças › menu ⋮ › **Permitir configurações restritas**. Depois ative de novo.
5. Em alguns celulares vale tirar o app da economia de bateria: Configurações › Apps › Minhas Finanças › Bateria › **Sem restrições**.

## Atualizações automáticas
A cada mudança enviada para este repositório, o GitHub Actions testa, gera o APK assinado e publica uma **Release** nova.
O app confere sozinho (ao abrir e a cada ~12h), mostra a notificação **"Atualização disponível"**, baixa e pede só a confirmação **Atualizar**. Seus dados são mantidos.

Na primeira atualização o Android pede para permitir que o app instale atualizações ("Permitir desta fonte").

**Assinatura:** todas as versões são assinadas com `app/release.p12`. A senha fica apenas no segredo `SIGNING_PASSWORD` do repositório (Settings › Secrets and variables › Actions). Guarde essa senha: sem ela não dá para publicar versões que atualizem o app instalado.

## Como usar
- **Resumo:** saldo do mês (entradas − gastos − custos fixos) e gastos por categoria.
- **Lançamentos:** tudo que entrou pelas notificações. Toque num item para mudar a categoria. O app **aprende**: os próximos gastos naquele estabelecimento já vêm na categoria certa, e os anteriores são corrigidos juntos.
- **Fixos:** aluguel, internet, luz, assinaturas… Entram em todos os meses.
- **Ajustes:** teste qualquer texto de notificação e veja as notificações de banco que o app não entendeu (dá pra copiar e mandar pra ajustar o leitor).

## Privacidade
Tudo fica salvo só no celular, sem internet, sem servidor e sem senha de banco. O app só guarda as notificações que reconhece como transação e as de banco que não conseguiu entender. WhatsApp, Instagram e afins nunca são lidos.

## Estrutura do código
- `core/NotificationParser.java` — lê o texto (valor, tipo, estabelecimento)
- `core/Categorizer.java` — categorias e palavras-chave
- `service/BankNotificationListener.java` — recebe as notificações do Android
- `data/Db.java` — banco de dados local (SQLite)
- `MainActivity.java` — telas
- `src/test/...` — testes com exemplos reais de notificação
