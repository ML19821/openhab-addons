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

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.Executor;

import org.eclipse.jdt.annotation.NonNullByDefault;

/**
 * Runs tasks one after the other on a shared thread pool, so that waiting tasks do not occupy its threads.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
public class SerialExecutor implements Executor {

    private final Executor pool;
    private final Queue<Runnable> waitingTasks = new ArrayDeque<>();
    private boolean running = false;

    public SerialExecutor(Executor pool) {
        this.pool = pool;
    }

    @Override
    public synchronized void execute(Runnable task) {
        waitingTasks.add(task);
        if (!running) {
            startNextTask();
        }
    }

    private synchronized void startNextTask() {
        Runnable task = waitingTasks.poll();
        running = task != null;
        if (task != null) {
            pool.execute(() -> {
                try {
                    task.run();
                } finally {
                    startNextTask();
                }
            });
        }
    }
}
