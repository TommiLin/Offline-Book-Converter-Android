package io.github.tommilin.bookconverter;

public final class EngineProgress {
    public interface Listener { void update(double fraction); }
    private final Listener listener;
    EngineProgress(Listener listener) { this.listener = listener; }
    public void update(double fraction) { listener.update(fraction); }
}
