package uz.fastbest.kartformat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Telefon açılınca otomatik eşitleme açıksa Claude köprüsünü yeniden başlatır. */
public class KopruBoot extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Kopru.sp(c).getBoolean("auto", false) && !Kopru.token(c).isEmpty()) KopruService.start(c, false);
    }
}
