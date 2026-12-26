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
package org.openhab.binding.amazonechocontrol.internal.connection;

import java.time.Duration;
import java.util.function.LongSupplier;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.http.HttpStatus;
import org.openhab.binding.amazonechocontrol.internal.ConnectionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link ThrottlePause} holds back one kind of request for a growing time while Amazon throttles it.
 * It is not thread-safe, its caller sends these requests one after the other.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
final class ThrottlePause {
    static final Duration FIRST_PAUSE = Duration.ofMinutes(1);
    static final Duration LONGEST_PAUSE = Duration.ofMinutes(10);

    private final Logger logger = LoggerFactory.getLogger(ThrottlePause.class);
    private final String requestName;
    private final LongSupplier nanoClock;
    private Duration pause = Duration.ZERO;
    private long pausedSinceNanos;

    ThrottlePause(String requestName, LongSupplier nanoClock) {
        this.requestName = requestName;
        this.nanoClock = nanoClock;
    }

    void requireOver() throws ConnectionException {
        Duration remaining = pause.minusNanos(nanoClock.getAsLong() - pausedSinceNanos);
        if (!pause.isZero() && remaining.isPositive()) {
            throw new ConnectionException(
                    requestName + " requests are throttled, paused for another " + remaining.toSeconds() + " s",
                    HttpStatus.TOO_MANY_REQUESTS_429, null);
        }
    }

    void extend() {
        pause = longerPause();
        pausedSinceNanos = nanoClock.getAsLong();
        logger.debug("Amazon throttles {} requests, next attempt in {} s", requestName, pause.toSeconds());
    }

    void end() {
        pause = Duration.ZERO;
    }

    private Duration longerPause() {
        Duration doubled = pause.isZero() ? FIRST_PAUSE : pause.multipliedBy(2);
        return doubled.compareTo(LONGEST_PAUSE) > 0 ? LONGEST_PAUSE : doubled;
    }
}
