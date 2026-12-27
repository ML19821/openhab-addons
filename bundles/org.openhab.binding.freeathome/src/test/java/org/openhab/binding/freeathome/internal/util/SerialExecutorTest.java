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
package org.openhab.binding.freeathome.internal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.Test;

/**
 * Tests that the pool never gets more than one task at a time.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
public class SerialExecutorTest {

    private final Queue<Runnable> pool = new ArrayDeque<>();
    private final List<String> finished = new ArrayList<>();
    private final SerialExecutor executor = new SerialExecutor(pool::add);

    @Test
    public void waitingTasksDoNotOccupyThePool() {
        executor.execute(() -> finished.add("first"));
        executor.execute(() -> finished.add("second"));
        assertEquals(1, pool.size());

        pool.remove().run();
        assertEquals(List.of("first"), finished);
        assertEquals(1, pool.size());

        pool.remove().run();
        assertEquals(List.of("first", "second"), finished);
        assertEquals(0, pool.size());
    }

    @Test
    public void taskAfterAPauseRuns() {
        executor.execute(() -> finished.add("first"));
        pool.remove().run();

        executor.execute(() -> finished.add("second"));
        pool.remove().run();

        assertEquals(List.of("first", "second"), finished);
    }

    @Test
    public void failedTaskDoesNotStopTheNextOne() {
        executor.execute(() -> {
            throw new IllegalStateException();
        });
        executor.execute(() -> finished.add("second"));

        assertThrows(IllegalStateException.class, () -> pool.remove().run());
        pool.remove().run();

        assertEquals(List.of("second"), finished);
    }
}
