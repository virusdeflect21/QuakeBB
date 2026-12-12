// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;
public final class QuakeBB extends QuakePlatform {
    protected QEngine createEngine() {
        QSession game=new QSession(new BBPlayer(),new Runnable() {
            public void run() { exitGame(); }
        });
        final BBMusic music=new BBMusic(id1URL());
        game.setMusic(new QSession.Music() {
            public boolean play(int track,boolean loop) { return music.play(track,loop); }
            public void stop() { music.stop(); }
            public void volume(int level) { music.volume(level); }
        });
        return game;
    }
}

