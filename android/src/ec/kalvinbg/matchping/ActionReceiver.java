package ec.kalvinbg.matchping;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Recibe los toques en los botones de las notificaciones (Aceptar, Listo, No listo). */
public class ActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context ctx, Intent intent) {
        final String cmd = intent.getStringExtra("cmd");
        final int nid = intent.getIntExtra("nid", -1);
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override public void run() {
                Net.Result res = cmd != null ? Net.post(ctx, cmd) : new Net.Result(false, false, "Orden vacía.");
                if (res.ok) {
                    if ("listo".equals(cmd) || "nolisto".equals(cmd)) {
                        ConnectionService.myAnswer = cmd;
                    }
                    if (nid > 0) {
                        ((NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(nid);
                        ConnectionService.silence(nid);
                    }
                } else {
                    ConnectionService.error(ctx, "No se pudo completar", res.msg.length() > 0 ? res.msg : "La orden falló.");
                }
                pending.finish();
            }
        }).start();
    }
}
