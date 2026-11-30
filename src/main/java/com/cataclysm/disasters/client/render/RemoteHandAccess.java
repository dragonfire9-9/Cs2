package com.cataclysm.disasters.client.render;

/** Implemented by the ItemInHandRenderer mixin: lets the remote hand control back to vanilla cleanly. */
public interface RemoteHandAccess {
    void nd$resetMainHand();
}
