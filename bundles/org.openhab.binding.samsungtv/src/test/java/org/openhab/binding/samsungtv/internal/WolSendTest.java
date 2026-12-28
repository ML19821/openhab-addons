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
package org.openhab.binding.samsungtv.internal;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.openhab.binding.samsungtv.internal.SamsungTvBindingConstants.POWER;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.openhab.binding.samsungtv.internal.config.SamsungTvConfiguration;
import org.openhab.binding.samsungtv.internal.handler.SamsungTvHandler;
import org.openhab.binding.samsungtv.internal.protocol.KeyCode;
import org.openhab.binding.samsungtv.internal.service.RemoteControllerService;
import org.openhab.core.library.types.OnOffType;

/**
 * Tests for {@link WolSend}
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
@SuppressWarnings("null")
public class WolSendTest {

    private static final long RESEND_DELAY_MS = 2000;

    private final SamsungTvHandler handler = mock(SamsungTvHandler.class);
    private final RemoteControllerService service = mock(RemoteControllerService.class);
    private final List<Runnable> wolJobs = new ArrayList<>();
    private final List<Runnable> resends = new ArrayList<>();

    @BeforeEach
    public void setUp() {
        handler.configuration = new SamsungTvConfiguration();
        handler.configuration.macAddress = "00:11:22:33:44:55";
        ScheduledFuture<?> job = mock(ScheduledFuture.class);
        ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
        doAnswer(invocation -> {
            wolJobs.add(invocation.getArgument(0));
            return job;
        }).when(scheduler).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(), any(TimeUnit.class));
        doAnswer(invocation -> {
            resends.add(invocation.getArgument(0));
            return job;
        }).when(scheduler).schedule(any(Runnable.class), eq(RESEND_DELAY_MS), any(TimeUnit.class));
        when(handler.getScheduler()).thenReturn(scheduler);
        when(service.checkConnection()).thenReturn(true);
        when(handler.findServiceInstance(RemoteControllerService.SERVICE_NAME)).thenReturn(Optional.of(service));
    }

    @Test
    public void powerOnReachesATvThatStaysInStandbyAfterWol() {
        when(handler.isStandbyConfirmed()).thenReturn(true);

        switchOn();

        InOrder inOrder = inOrder(handler, service);
        // marked as waking first, so a repeated ON command cannot send the key again
        inOrder.verify(handler).setModeOnWake(false);
        inOrder.verify(service).sendKeys(KeyCode.KEY_POWER);
        verify(service, never()).handleCommand(any(), any());
    }

    @Test
    public void aTvThatWolWokeStillCountsAsWaking() {
        switchOn();

        verify(service).handleCommand(POWER, OnOffType.ON);
        verify(service, never()).sendKeys(any(KeyCode.class));
        verify(handler, never()).setModeOnWake(anyBoolean());
    }

    private void switchOn() {
        new WolSend(handler).send(POWER, OnOffType.ON);
        wolJobs.forEach(Runnable::run);
        resends.forEach(Runnable::run);
    }
}
