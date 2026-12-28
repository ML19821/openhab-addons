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

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * The {@link PowerCheck} asks a TV whether it is on after it announced itself over UPnP while power is not ON. A TV
 * that comes back from a power cut announces itself in standby, and switching it on later only repeats the
 * announcement. A TV in standby announces itself too, so an announcement never sets power OFF. A TV woken by a key
 * may not announce itself at all, so it is asked until it reports on.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
class PowerCheck {

    static final int CHECKS_AFTER_KEY = 10;

    private final AtomicBoolean queued = new AtomicBoolean();
    private final AtomicInteger checksLeft = new AtomicInteger();
    private final Object handlerLock;
    private final Consumer<Runnable> afterAnnouncements;
    private final BooleanSupplier awaitsPowerOn;
    private final BooleanSupplier artModeTv;
    private final BooleanSupplier reportedOn;
    private final Runnable poweredOn;

    PowerCheck(Object handlerLock, Consumer<Runnable> afterAnnouncements, BooleanSupplier awaitsPowerOn,
            BooleanSupplier artModeTv, BooleanSupplier reportedOn, Runnable poweredOn) {
        this.handlerLock = handlerLock;
        this.afterAnnouncements = afterAnnouncements;
        this.awaitsPowerOn = awaitsPowerOn;
        this.artModeTv = artModeTv;
        this.reportedOn = reportedOn;
        this.poweredOn = poweredOn;
    }

    /**
     * Announcements arrive in bursts, and all of them that arrive while a check is queued share that check.
     */
    void announced() {
        if (mayBeOn()) {
            queueCheck();
        }
    }

    void askUntilOn() {
        if (mayBeOn()) {
            checksLeft.set(CHECKS_AFTER_KEY);
            queueCheck();
        }
    }

    /**
     * A handler that finds the TV on for the first time may be online already, so nothing else reports the power.
     */
    void foundOn(Runnable takeSettings) {
        boolean awaitedPowerOn = awaitsPowerOn.getAsBoolean();
        takeSettings.run();
        if (awaitedPowerOn && !artModeTv.getAsBoolean()) {
            poweredOn.run();
        }
    }

    private void check() {
        queued.set(false);
        if (!mayBeOn()) {
            checksLeft.set(0);
        } else if (reportedOn.getAsBoolean()) {
            checksLeft.set(0);
            synchronized (handlerLock) {
                if (mayBeOn()) {
                    poweredOn.run();
                }
            }
        } else if (checksLeft.decrementAndGet() > 0) {
            queueCheck();
        }
    }

    private void queueCheck() {
        if (queued.compareAndSet(false, true)) {
            afterAnnouncements.accept(this::check);
        }
    }

    private boolean mayBeOn() {
        return awaitsPowerOn.getAsBoolean() && !artModeTv.getAsBoolean();
    }
}
