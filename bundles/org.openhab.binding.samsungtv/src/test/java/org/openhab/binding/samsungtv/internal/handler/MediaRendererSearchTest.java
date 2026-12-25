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

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.client.HttpClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jupnp.UpnpService;
import org.jupnp.model.message.header.UDADeviceTypeHeader;
import org.jupnp.model.meta.Device;
import org.jupnp.model.meta.RemoteDevice;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.io.net.http.WebSocketFactory;
import org.openhab.core.io.transport.upnp.UpnpIOService;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.ThingHandlerCallback;

/**
 * Tests that {@link SamsungTvHandler} searches for a missing MediaRenderer
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
public class MediaRendererSearchTest {

    private static final String TV = "192.0.2.1";
    private static final String OTHER_HOST = "192.0.2.2";

    private final UpnpService upnpService = mock(UpnpService.class, RETURNS_DEEP_STUBS);
    private final Thing thing = mock(Thing.class);
    private @NonNullByDefault({}) SamsungTvHandler handler;

    @BeforeEach
    public void setUp() {
        when(thing.getUID()).thenReturn(new ThingUID("samsungtv:tv:test"));
        when(thing.getStatus()).thenReturn(ThingStatus.ONLINE);
        when(thing.getStatusInfo()).thenReturn(new ThingStatusInfo(ThingStatus.ONLINE, ThingStatusDetail.NONE, null));
        when(thing.getConfiguration())
                .thenReturn(new Configuration(Map.of("hostName", TV, "protocol", "None", "refreshInterval", 1000)));
        handler = new SamsungTvHandler(thing, mock(UpnpIOService.class), upnpService, mock(WebSocketFactory.class),
                mock(HttpClient.class));
        handler.setCallback(mock(ThingHandlerCallback.class));
        handler.initialized = true;
    }

    private RemoteDevice device(String host, String type) {
        RemoteDevice device = mock(RemoteDevice.class, RETURNS_DEEP_STUBS);
        try {
            when(device.getIdentity().getDescriptorURL()).thenReturn(URI.create("http://" + host + ":9197/").toURL());
        } catch (java.net.MalformedURLException e) {
            throw new IllegalArgumentException(e);
        }
        when(device.getIdentity().getUdn().getIdentifierString()).thenReturn(type);
        when(device.getDetails().getModelDetails().getModelName()).thenReturn("QE65Q80TATXXH");
        when(device.getType().getType()).thenReturn(type);
        return device;
    }

    private void announce(RemoteDevice device) {
        when(upnpService.getRegistry().getDevices()).thenReturn(List.<Device> of(device));
        handler.remoteDeviceAdded(upnpService.getRegistry(), device);
    }

    private void verifySearches(int count) {
        verify(upnpService.getControlPoint(), times(count))
                .search(argThat(header -> header instanceof UDADeviceTypeHeader
                        && "urn:schemas-upnp-org:device:MediaRenderer:1".equals(header.getString())), anyInt());
    }

    @Test
    public void otherDeviceOfTheTvSearchesForTheMissingMediaRenderer() {
        announce(device(TV, "dialreceiver"));
        verifySearches(1);
    }

    @Test
    public void foundMediaRendererIsNotSearchedFor() {
        announce(device(TV, "MediaRenderer"));
        announce(device(TV, "dialreceiver"));
        verifySearches(0);
    }

    @Test
    public void deviceOfAnotherHostSearchesNothing() {
        announce(device(OTHER_HOST, "dialreceiver"));
        verifySearches(0);
    }
}
