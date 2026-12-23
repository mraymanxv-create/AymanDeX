package [invalid URL];

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

public class DexAccessibilityService extends AccessibilityService {
    public static volatile DexAccessibilityService instance = null;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    private int[] getScreenSize() {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    public boolean tap(float xRatio, float yRatio) {
        int[] size = getScreenSize();
        float x = Math.max(0, Math.min(size[0] - 1, xRatio * size[0]));
        float y = Math.max(0, Math.min(size[1] - 1, yRatio * size[1]));
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 60))
                .build();
        return dispatchGesture(gesture, null, null);
    }

    public boolean swipe(float x1Ratio, float y1Ratio, float x2Ratio, float y2Ratio, long durationMs) {
        int[] size = getScreenSize();
        float x1 = Math.max(0, Math.min(size[0] - 1, x1Ratio * size[0]));
        float y1 = Math.max(0, Math.min(size[1] - 1, y1Ratio * size[1]));
        float x2 = Math.max(0, Math.min(size[0] - 1, x2Ratio * size[0]));
        float y2 = Math.max(0, Math.min(size[1] - 1, y2Ratio * size[1]));
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        long dur = Math.max(80, Math.min(1200, durationMs));
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, dur))
                .build();
        return dispatchGesture(gesture, null, null);
    }

    public boolean pressGlobal(int action) {
        return performGlobalAction(action);
    }
}
