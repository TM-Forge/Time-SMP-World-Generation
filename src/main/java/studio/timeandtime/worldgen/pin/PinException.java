package studio.timeandtime.worldgen.pin;

/** Fail-closed pin error: startup must be refused rather than generate with the wrong bundle. */
public final class PinException extends RuntimeException {
    public PinException(String message) {
        super(message);
    }

    public PinException(String message, Throwable cause) {
        super(message, cause);
    }
}
