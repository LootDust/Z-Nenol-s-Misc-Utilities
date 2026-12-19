package com.lootdust.zmu.api.exception;

import java.io.IOException;

/**
 * Thrown from the pack metadata validator to make NeoForge skip the whole mod resource pack.
 * Its stack trace is intentionally not logged for this specific exception; ZMU logs one concise line instead.
 */
public final class BrokenModPackException extends IOException {
    private final String packId;
    private final String section;

    public BrokenModPackException(String packId, String section, Throwable cause) {
        super("ZMU: Discarding broken mod pack " + packId
                + (section == null ? "" : " (invalid metadata section '" + section + "')"), cause);
        this.packId = packId;
        this.section = section;
    }

    public String packId() {
        return packId;
    }

    public String section() {
        return section;
    }
}
