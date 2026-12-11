package com.financas.app.update;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;

import com.financas.app.MainActivity;
import com.financas.app.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Atualização automática pelo GitHub Releases.
 * O GitHub publica um APK novo a cada mudança; o app confere, avisa por notificação
 * e instala quando você toca em "Atualizar".
 */
public final class Updater {
    private Updater() {}

    public static final String REPO = "matheussais/minhas-finan-as-";
    private static final String CHANNEL = "updates";
    private static final int JOB_ID = 4201;
    private static final int NOTIF_ID = 4202;
    public static final String EXTRA_UPDATE = "open_update";
    static final String PREF_LAST_URL = "last_update_url";

    /** Link da página de versões (plano B: baixar e instalar pelo navegador). */
    public static String releasesPage() {
        return "https://github.com/" + REPO + "/releases/latest";
    }

    public static class Release {
        public int versionCode;
        public String name, url, notes;
    }

    /** Versão instalada (número que sobe a cada atualização). */
    @SuppressWarnings("deprecation")
    public static int currentVersion(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public static String currentVersionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** Motivo da última falha ao consultar (null = deu certo). */
    public static volatile String lastError;

    /**
     * Consulta a última versão publicada. Rode fora da thread principal. Retorna null se não conseguir
     * (veja lastError). Usa o redirecionamento de github.com/.../releases/latest, que não tem o limite de
     * 60 consultas por hora da API (estoura fácil na internet do celular).
     */
    public static Release fetchLatest() {
        lastError = null;
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL("https://github.com/" + REPO + "/releases/latest").openConnection();
            con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(15000);
            con.setReadTimeout(15000);
            con.setRequestProperty("User-Agent", "MinhasFinancas-Android");
            int code = con.getResponseCode();
            String location = con.getHeaderField("Location");
            if (code < 300 || code >= 400 || location == null) {
                lastError = "resposta inesperada do GitHub (" + code + ")";
                return null;
            }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("/tag/v(\\d+)").matcher(location);
            if (!m.find()) {
                lastError = "nenhuma versão publicada";
                return null;
            }
            Release r = new Release();
            r.versionCode = Integer.parseInt(m.group(1));
            r.name = "Versão 1." + r.versionCode;
            r.url = "https://github.com/" + REPO + "/releases/download/v" + r.versionCode + "/MinhasFinancas.apk";
            r.notes = fetchNotes(r.versionCode);
            return r;
        } catch (Exception e) {
            lastError = "sem conexão com o GitHub";
            return null;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /** Texto da versão (opcional: se a API falhar, fica vazio). */
    private static String fetchNotes(int version) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL("https://api.github.com/repos/" + REPO + "/releases/tags/v" + version).openConnection();
            con.setConnectTimeout(8000);
            con.setReadTimeout(8000);
            con.setRequestProperty("Accept", "application/vnd.github+json");
            con.setRequestProperty("User-Agent", "MinhasFinancas-Android");
            if (con.getResponseCode() != 200) return "";
            String body = new JSONObject(readAll(con.getInputStream())).optString("body", "");
            int cut = body.indexOf("Co-Authored-By");
            return (cut > 0 ? body.substring(0, cut) : body).trim();
        } catch (Exception e) {
            return "";
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /** Retorna a versão nova, se houver. Rode fora da thread principal. */
    public static Release checkForUpdate(Context c) {
        Release r = fetchLatest();
        if (r != null && r.versionCode > currentVersion(c)) return r;
        return null;
    }

    // ---------- Verificação em segundo plano ----------

    /** Agenda a verificação automática (a cada ~12 horas, com internet). */
    public static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == JOB_ID) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(c, UpdateJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(12L * 60 * 60 * 1000)
                .setPersisted(true)
                .build();
        try {
            js.schedule(job);
        } catch (RuntimeException ignored) {
            // Nunca derrubar o app por causa do agendamento; a verificação ao abrir continua funcionando.
        }
    }

    /** Mostra a notificação "Atualização disponível". */
    public static void notifyUpdate(Context c, Release r) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Atualizações do app", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(c, MainActivity.class).putExtra(EXTRA_UPDATE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_update)
                .setContentTitle("Atualização disponível")
                .setContentText(r.name + " — toque para atualizar")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(NOTIF_ID, n);
        } catch (SecurityException ignored) {
            // Notificações desativadas pelo usuário.
        }
    }

    // ---------- Instalação ----------

    public interface Progress {
        void onProgress(int percent);
    }

    /**
     * Baixa o APK e entrega para o instalador do Android (ele pede a confirmação "Atualizar").
     * Rode fora da thread principal. Lança exceção se falhar.
     */
    public static void downloadAndInstall(Context c, Release r, Progress progress) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(r.url).openConnection();
        con.setRequestProperty("User-Agent", "MinhasFinancas-Android");
        con.setConnectTimeout(20000);
        con.setReadTimeout(30000);
        con.setInstanceFollowRedirects(true);
        int code = con.getResponseCode();
        if (code != 200) throw new Exception("Download falhou (HTTP " + code + ")");
        long total = con.getContentLengthLong();

        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        // Sem setRequireUserAction: o Android mostra a confirmação "Atualizar" (app fora da loja não pode se
        // atualizar em silêncio). Guardamos o link para o plano B, caso o instalador recuse.
        c.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putString(PREF_LAST_URL, r.url).apply();
        int sessionId = installer.createSession(params);
        PackageInstaller.Session session = installer.openSession(sessionId);
        try (InputStream in = con.getInputStream();
             OutputStream out = session.openWrite("app.apk", 0, total > 0 ? total : -1)) {
            byte[] buf = new byte[64 * 1024];
            long done = 0;
            int n, last = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (total > 0) {
                    int pct = (int) (done * 100 / total);
                    if (pct != last) { last = pct; progress.onProgress(pct); }
                }
            }
            session.fsync(out);
        } catch (Exception e) {
            session.abandon();
            throw e;
        } finally {
            con.disconnect();
        }
        Intent result = new Intent(c, InstallResultReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        PendingIntent pi = PendingIntent.getBroadcast(c, sessionId, result, flags);
        session.commit(pi.getIntentSender());
        session.close();
    }

    private static String readAll(InputStream in) throws Exception {
        try (InputStream is = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = is.read(b)) > 0) bo.write(b, 0, n);
            return bo.toString("UTF-8");
        }
    }
}
