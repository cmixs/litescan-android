package tw.litescan.pocket;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class ScanTile extends TileService {
    static final String SCAN = "tw.litescan.pocket.QUICK_SCAN";

    @Override public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setContentDescription("輕掃，開啟掃碼");
            tile.updateTile();
        }
    }

    @Override public void onClick() {
        super.onClick();
        if (isLocked()) unlockAndRun(this::launchScanner);
        else launchScanner();
    }

    @SuppressWarnings("deprecation")
    private void launchScanner() {
        Intent intent = new Intent(this, Scan.class).setAction(SCAN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP |
                      Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
