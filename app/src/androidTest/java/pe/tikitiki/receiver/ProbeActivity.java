package pe.tikitiki.receiver;

import android.app.Activity;
import android.os.Bundle;
import android.view.MotionEvent;
import android.widget.Button;
import android.util.Log;

// Runs in the separate test APK. Only installed on the disposable emulator.
public class ProbeActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Button target = new Button(this);
        target.setText("Recibir gestos");
        target.setOnClickListener(v -> Log.i("TikiProbe", "CLICK"));
        setContentView(target);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP)
            Log.i("TikiProbe", "UP " + Math.round(e.getRawX()) + " " + Math.round(e.getRawY()));
        return super.dispatchTouchEvent(e);
    }
}
