package com.cinemamod.webdisplays;




final class TabletPlayback {
    private TabletPlayback() {}

    // Freeze timers and scripts as well as media. Only restart players that we paused.
    static final String PAUSE = """
            (() => {
                const key = Symbol.for('webdisplays.paused');
                if (window[key]) return;
                const playing = Array.from(document.querySelectorAll('audio,video'))
                    .filter(media => !media.paused && !media.ended);
                window[key] = playing;
                for (const media of playing) media.pause();
            })()
            """;
    static final String RESUME = """
            (() => {
                const key = Symbol.for('webdisplays.paused');
                const playing = window[key] || [];
                delete window[key];
                for (const media of playing) {
                    if (media.isConnected && media.paused && !media.ended) media.play().catch(() => {});
                }
            })()
            """;
}
