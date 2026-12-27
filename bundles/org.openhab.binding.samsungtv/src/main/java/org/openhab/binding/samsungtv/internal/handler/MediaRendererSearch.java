/*
 * Copyright (c) 2010-2026 Contributors to the openHAB project
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License 2.0 which is available at
 * http://www.eclipse.org/legal/epl-2.0
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.openhab.binding.samsungtv.internal.handler;

import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * The {@link MediaRendererSearch} searches for the MediaRenderer of a TV if jUPnP knows only other devices of the TV.
 * jUPnP does not add a device whose description cannot be read, and the TV may not announce it again for a long time.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
class MediaRendererSearch {

    // jUPnP stops reading a description after five failures that are less than ten minutes apart
    static final Duration REPEAT_INTERVAL = Duration.ofMinutes(15);

    private final Consumer<Runnable> afterAnnouncements;
    private final BooleanSupplier missing;
    private final Runnable search;
    private final LongSupplier nanoTime;
    private boolean queued = false;
    private long lastSearch;

    MediaRendererSearch(Consumer<Runnable> afterAnnouncements, BooleanSupplier missing, Runnable search,
            LongSupplier nanoTime) {
        this.afterAnnouncements = afterAnnouncements;
        this.missing = missing;
        this.search = search;
        this.nanoTime = nanoTime;
        lastSearch = beforeInterval();
    }

    void devicesChecked() {
        queueSearch(false);
    }

    void knownDeviceAnnounced() {
        queueSearch(true);
    }

    synchronized void tvWoken() {
        lastSearch = beforeInterval();
    }

    private long beforeInterval() {
        return nanoTime.getAsLong() - REPEAT_INTERVAL.toNanos();
    }

    private void queueSearch(boolean onlyAfterInterval) {
        if (missing.getAsBoolean() && reserveSearch(onlyAfterInterval)) {
            afterAnnouncements.accept(this::searchIfStillMissing);
        }
    }

    private synchronized boolean reserveSearch(boolean onlyAfterInterval) {
        if (queued || (onlyAfterInterval && nanoTime.getAsLong() - lastSearch < REPEAT_INTERVAL.toNanos())) {
            return false;
        }
        queued = true;
        return true;
    }

    private void searchIfStillMissing() {
        boolean stillMissing = missing.getAsBoolean();
        synchronized (this) {
            queued = false;
            if (stillMissing) {
                lastSearch = nanoTime.getAsLong();
            }
        }
        if (stillMissing) {
            search.run();
        }
    }
}
