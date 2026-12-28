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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.openhab.binding.samsungtv.internal.SamsungTvBindingConstants.POWER;

import java.util.Map;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.client.HttpClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jupnp.UpnpService;
import org.openhab.binding.samsungtv.internal.config.SamsungTvConfiguration;
import org.openhab.binding.samsungtv.internal.handler.SamsungTvHandler.TVProperties;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.io.net.http.WebSocketFactory;
import org.openhab.core.io.transport.upnp.UpnpIOService;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.ThingHandlerCallback;

/**
 * Tests for {@link SamsungTvHandler}
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
@SuppressWarnings("null")
public class SamsungTvHandlerTest {

    private final SamsungTvHandler handler = mock(SamsungTvHandler.class);
    private final TVProperties properties = mock(TVProperties.class);

    @BeforeEach
    public void setUp() {
        handler.configuration = new SamsungTvConfiguration();
        when(handler.fetchTVProperties(anyInt(), anyInt())).thenReturn(properties);
        when(handler.isTvWithoutArtModeReported(anyString())).thenCallRealMethod();
        when(properties.getPowerState()).thenReturn("standby");
    }

    @Test
    public void onlyTheReportedPowerStateCounts() {
        assertTrue(handler.isTvWithoutArtModeReported("standby"));
        assertFalse(handler.isTvWithoutArtModeReported("on"));
    }

    @Test
    public void aFrameTvIsNeverReported() {
        when(properties.getFrameTVSupport()).thenReturn(true);

        assertFalse(handler.isTvWithoutArtModeReported("standby"));
    }

    @Test
    public void aTvThatReportsOnAfterTheKeySetsPowerOn() {
        ThingUID uid = new ThingUID("samsungtv:tv:test");
        Thing thing = mock(Thing.class);
        when(thing.getUID()).thenReturn(uid);
        when(thing.getStatus()).thenReturn(ThingStatus.ONLINE);
        when(thing.getConfiguration()).thenReturn(new Configuration(Map.of(SamsungTvConfiguration.PROTOCOL,
                SamsungTvConfiguration.PROTOCOL_WEBSOCKET, SamsungTvConfiguration.REFRESH_INTERVAL, 1000)));
        ThingHandlerCallback callback = mock(ThingHandlerCallback.class);
        SamsungTvHandler handler = new SamsungTvHandler(thing, mock(UpnpIOService.class),
                mock(UpnpService.class, RETURNS_DEEP_STUBS), mock(WebSocketFactory.class), mock(HttpClient.class)) {
            @Override
            public TVProperties fetchTVProperties(int ms, int retryCount) {
                return properties;
            }
        };
        handler.setCallback(callback);
        try {
            handler.putOnline();
            when(properties.getPowerState()).thenReturn("on");

            handler.askUntilOn();

            verify(callback, timeout(10000)).stateUpdated(new ChannelUID(uid, POWER), OnOffType.ON);
        } finally {
            handler.dispose();
        }
    }
}
