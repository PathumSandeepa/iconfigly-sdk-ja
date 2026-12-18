package dev.iconfigly.client;

public class IconfiglyException extends RuntimeException {

    private final int statusCode;

    public IconfiglyException(String message) {
        super(message);
        this.statusCode = 0;
    }

    public IconfiglyException(String message, Throwable cause) {
        super(message, cause);
        this.statusCode = 0;
    }

    public IconfiglyException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int statusCode() {
        return statusCode;
    }
}
