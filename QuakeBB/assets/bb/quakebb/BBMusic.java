// QuakeBB. GPL-2.0-or-later.
package quakebb;

import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.media.Manager;
import javax.microedition.media.Player;
import javax.microedition.media.control.VolumeControl;

/** Optional, separately supplied CD audio tracks. No music ships in pak0.
 * Pass the URL of the id1 directory, e.g. file:///SDCard/Quake/id1/. */
public final class BBMusic {
    private final String folder;
    private Player current;
    private int number, gain = 100;
    private String error;
    public BBMusic(String id1URL) {
        if (!id1URL.startsWith("file:///")) throw new IllegalArgumentException();
        folder = id1URL + (id1URL.endsWith("/") ? "music/" : "/music/");
    }

    public String lastError() { return error; }
    public void volume(int level) {
        gain = Math.min(100, Math.max(0, level));
        if (current != null) {
            VolumeControl volume = (VolumeControl)current.getControl("VolumeControl");
            if (volume != null) volume.setLevel(gain);
        }
    }

    /** Call on level change with the worldspawn 'sounds' value or CD command. */
    public boolean play(int track, boolean repeat) {
        if (current != null && track == number && current.getState() == Player.STARTED)
            return true;
        stop();
        error = null;
        if (track < 2 || track > 99) return false;
        String base = folder + "track" + (track < 10 ? "0" : "") + track;
        for (int i = 0; i < 2; i++) {
            String path = base + (i == 0 ? ".mp3" : ".wav");
            try {
                FileConnection f = (FileConnection)Connector.open(path, Connector.READ);
                try { if (!f.exists() || f.isDirectory()) continue; }
                finally { f.close(); }
                current = Manager.createPlayer(path);
                current.realize();
                current.setLoopCount(repeat ? -1 : 1);
                volume(gain);
                current.start();
                number = track;
                error = null;
                return true;
            } catch (Exception e) {
                error = e.toString();
                stop();
            }
        }
        return false;
    }

    public void stop() {
        Player p = current;
        current = null;
        number = 0;
        if (p != null) p.close();
    }
}
