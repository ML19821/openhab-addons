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

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;
import org.openhab.binding.amazonechocontrol.internal.ConnectionException;

/**
 * The {@link ThrottlePauseTest} contains tests for the length of the pauses after throttled requests
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
public class ThrottlePauseTest {
    private Duration now = Duration.ofDays(-1);
    private final ThrottlePause pause = new ThrottlePause("test", () -> now.toNanos());

    @Test
    public void testThePauseDoublesUpToTenMinutes() {
        List<Long> pausedMinutes = new ArrayList<>();
        for (int attempt = 0; attempt < 6; attempt++) {
            pause.extend();
            pausedMinutes.add(minutesUntilThePauseIsOver());
        }

        assertThat(pausedMinutes, contains(1L, 2L, 4L, 8L, 10L, 10L));
    }

    @Test
    public void testASuccessStartsAgainWithTheFirstPause() {
        pause.extend();
        pause.extend();
        pause.end();

        pause.extend();

        assertThat(minutesUntilThePauseIsOver(), is(1L));
    }

    @Test
    public void testNothingIsPausedBeforeTheFirstThrottledRequest() {
        assertThat(isOver(), is(true));
    }

    private long minutesUntilThePauseIsOver() {
        for (long minutes = 0; minutes <= 60; minutes++) {
            if (isOver()) {
                return minutes;
            }
            now = now.plusMinutes(1);
        }
        throw new AssertionError("still paused after an hour");
    }

    private boolean isOver() {
        try {
            pause.requireOver();
            return true;
        } catch (ConnectionException e) {
            return false;
        }
    }
}
