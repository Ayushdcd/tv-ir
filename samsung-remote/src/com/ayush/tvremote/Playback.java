package com.ayush.tvremote;

/** Whatever is playing on the TV, so the bar in the app and the notification can control it. */
class Playback {
    static class State {
        boolean active, playing;
        int position, duration;
        String title = "", videoId = "";
    }

    /** All of these use the network. */
    interface Player {
        State read() throws Exception;
        void play() throws Exception;
        void pause() throws Exception;
        void seek(int seconds) throws Exception;
        void stop() throws Exception;
    }

    static volatile Player current;

    /** A video cast from the phone, shown by the TV's media player. */
    static class Cast implements Player {
        private final String tv, title;

        Cast(String tv, String title) {
            this.tv = tv;
            this.title = title;
        }

        public State read() throws Exception {
            State s = new State();
            String state = Dlna.state(tv);
            int[] at = Dlna.position(tv);
            s.playing = state.equals("PLAYING") || state.equals("TRANSITIONING");
            s.active = s.playing || state.startsWith("PAUSED");
            s.position = at[0];
            s.duration = at[1];
            s.title = title;
            return s;
        }

        public void play() throws Exception { Dlna.resume(tv); }
        public void pause() throws Exception { Dlna.pause(tv); }
        public void seek(int seconds) throws Exception { Dlna.seek(tv, seconds); }
        public void stop() throws Exception { Dlna.stop(tv); }
    }
}
