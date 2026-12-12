// QuakeBB. GPL-2.0-or-later.
package quakebb;

import javax.microedition.media.Manager;
import javax.microedition.media.Player;
import javax.microedition.media.PlayerListener;

/** BlackBerry OS 6 MMAPI output. A decoder error leaves gameplay operational.
 * MMAPI takes the audio thread, not the game/render thread, through prefetch. */
public final class BBPlayer implements QSound.Output, Runnable, PlayerListener {
    private volatile boolean closed;
    private volatile String error;
    private volatile Player player;
    private QSoundStream stream;

    public String lastError() { return error; }
    public boolean running() {
        Player p = player;
        return p != null && p.getState() == Player.STARTED;
    }

    public synchronized void start(QSound mixer) {
        if (closed || stream != null) return;
        stream = new QSoundStream(mixer, true);
        try { new Thread(this).start(); }
        catch (RuntimeException e) { error = e.toString(); stream.close(); }
    }

    public void run() {
        Player p = null;
        boolean started = false;
        try {
            String type = "audio/x-wav";
            String[] supported = Manager.getSupportedContentTypes(null);
            if (supported != null) for (int i = 0; i < supported.length; i++) {
                if ("audio/wav".equals(supported[i])) { type = supported[i]; break; }
            }
            if (closed) return;
            p = Manager.createPlayer(stream, type);
            synchronized (this) {
                if (closed) return;
                player = p;
            }
            p.addPlayerListener(this);
            p.realize();
            p.prefetch();
            p.start();
            started = true;
        } catch (Exception ex) {
            if (!closed) error = ex.toString();
        } finally {
            if (!started) {
                stream.close();
                if (p != null) p.close();
                player = null;
            }
        }
    }

    public void playerUpdate(Player source, String event, Object message) {
        if (closed) return;
        if (PlayerListener.ERROR.equals(event) || PlayerListener.DEVICE_UNAVAILABLE.equals(event))
            error = event + ": " + message;
        else if (PlayerListener.END_OF_MEDIA.equals(event))
            error = "MMAPI reached the end of the sound stream";
    }

    public void close() {
        Player p;
        synchronized (this) {
            if (closed) return;
            closed = true;
            if (stream != null) stream.close();
            p = player;
            player = null;
        }
        if (p != null) p.close();
    }
}
