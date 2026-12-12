package com.finance.backend.transactions;

/** An update without {@code If-Match}: it could silently overwrite a newer version, so it is refused. */
public class VersionRequiredException extends RuntimeException {

    public VersionRequiredException() {
        super("Send the version you edited in an If-Match header.");
    }
}
