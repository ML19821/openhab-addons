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

import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.client.HttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jupnp.UpnpService;
import org.jupnp.model.message.header.UDADeviceTypeHeader;
import org.jupnp.model.meta.RemoteDevice;
import org.jupnp.registry.Registry;
import org.openhab.binding.samsungtv.internal.SamsungTvBindingConstants;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.io.net.http.WebSocketFactory;
import org.openhab.core.io.transport.upnp.UpnpIOService;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.ThingHandlerCallback;

/**
 * Tests for {@link MediaRendererSearch} and its use in {@link SamsungTvHandler}
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
public class MediaRendererSearchTest {

    private static final String TV = "192.0.2.1";
    private static final String OTHER_HOST = "192.0.2.2";

    private final List<RemoteDevice> registered = new ArrayList<>();
    private final Queue<Runnable> queuedSearches = new ArrayDeque<>();
    private boolean missing = true;
    private int searches = 0;
    private long now = 0;
    private final MediaRendererSearch mediaRendererSearch = new MediaRendererSearch(queuedSearches::add, () -> missing,
            () -> searches++, () -> now);

    @SuppressWarnings("null")
    private final UpnpService upnpService = mock(UpnpService.class, RETURNS_DEEP_STUBS);
    @SuppressWarnings("null")
    private final Thing thing = mock(Thing.class);
    private @NonNullByDefault({}) SamsungTvHandler handler;

    @BeforeEach
    @SuppressWarnings("null")
    public void setUp() {
        when(thing.getUID()).thenReturn(new ThingUID("samsungtv:tv:test"));
        when(thing.getStatus()).thenReturn(ThingStatus.ONLINE);
        when(thing.getStatusInfo()).thenReturn(new ThingStatusInfo(ThingStatus.ONLINE, ThingStatusDetail.NONE, null));
        when(thing.getConfiguration())
                .thenReturn(new Configuration(Map.of("hostName", TV, "protocol", "Legacy", "refreshInterval", 1000)));
        handler = new SamsungTvHandler(thing, mock(UpnpIOService.class), upnpService, mock(WebSocketFactory.class),
                mock(HttpClient.class));
        handler.setCallback(mock(ThingHandlerCallback.class));
        handler.initialized = true;
    }

    @AfterEach
    public void tearDown() {
        handler.dispose();
    }

    private void runQueuedSearches() {
        while (!queuedSearches.isEmpty()) {
            queuedSearches.remove().run();
        }
    }

    @SuppressWarnings("null")
    private RemoteDevice register(String host, String type) throws Exception {
        RemoteDevice device = mock(RemoteDevice.class, RETURNS_DEEP_STUBS);
        when(device.getIdentity().getDescriptorURL()).thenReturn(URI.create("http://" + host + ":9197/").toURL());
        when(device.getIdentity().getUdn().getIdentifierString()).thenReturn(type);
        when(device.getDetails().getModelDetails().getModelName()).thenReturn("QE65Q80TATXXH");
        when(device.getType().getType()).thenReturn(type);
        registered.add(device);
        Registry registry = upnpService.getRegistry();
        doReturn(registered).when(registry).getDevices();
        doReturn(registered).when(registry).getRemoteDevices();
        return device;
    }

    private void add(String host, String type) throws Exception {
        handler.remoteDeviceAdded(upnpService.getRegistry(), register(host, type));
    }

    private void verifySearch() {
        verify(upnpService.getControlPoint(), timeout(10000))
                .search(argThat(header -> header instanceof UDADeviceTypeHeader
                        && "urn:schemas-upnp-org:device:MediaRenderer:1".equals(header.getString())), eq(1));
    }

    @Test
    public void burstOfDevicesGivesOneSearch() {
        mediaRendererSearch.devicesChecked();
        mediaRendererSearch.devicesChecked();
        runQueuedSearches();
        assertEquals(1, searches);
    }

    @Test
    public void mediaRendererFoundBeforeTheQueuedSearchRunsIsNotSearchedFor() {
        mediaRendererSearch.devicesChecked();
        missing = false;
        runQueuedSearches();
        assertEquals(0, searches);
    }

    @Test
    public void mediaRendererLostAfterItWasFoundIsSearchedFor() {
        mediaRendererSearch.devicesChecked();
        missing = false;
        runQueuedSearches();
        missing = true;
        mediaRendererSearch.knownDeviceAnnounced();
        runQueuedSearches();
        assertEquals(1, searches);
    }

    @Test
    public void deviceAfterASearchSearchesAgain() {
        mediaRendererSearch.devicesChecked();
        runQueuedSearches();
        mediaRendererSearch.devicesChecked();
        runQueuedSearches();
        assertEquals(2, searches);
    }

    @Test
    public void nothingIsQueuedWhileTheMediaRendererIsKnown() {
        missing = false;
        mediaRendererSearch.devicesChecked();
        assertTrue(queuedSearches.isEmpty());
    }

    @Test
    public void knownDeviceAnnouncedSoonAfterASearchDoesNotSearchAgain() {
        mediaRendererSearch.knownDeviceAnnounced();
        runQueuedSearches();
        assertEquals(1, searches);

        now += MediaRendererSearch.REPEAT_INTERVAL.toNanos() - 1;
        mediaRendererSearch.knownDeviceAnnounced();
        runQueuedSearches();
        assertEquals(1, searches);

        now++;
        mediaRendererSearch.knownDeviceAnnounced();
        runQueuedSearches();
        assertEquals(2, searches);
    }

    @Test
    public void knownDeviceAnnouncedAfterTheSearchForAFoundDeviceDoesNotSearchAgain() {
        mediaRendererSearch.devicesChecked();
        runQueuedSearches();
        mediaRendererSearch.knownDeviceAnnounced();
        assertTrue(queuedSearches.isEmpty());
    }

    @Test
    public void knownDeviceAnnouncedWhileASearchStartsDoesNotSearchAgain() {
        Queue<Runnable> announcements = new ArrayDeque<>();
        MediaRendererSearch search = new MediaRendererSearch(queuedSearches::add, () -> {
            if (!announcements.isEmpty()) {
                announcements.remove().run();
            }
            return true;
        }, () -> searches++, () -> now);
        search.knownDeviceAnnounced();
        announcements.add(search::knownDeviceAnnounced);
        runQueuedSearches();
        assertEquals(1, searches);
    }

    @Test
    public void knownDeviceOfTheTvSearchesForTheMediaRenderer() throws Exception {
        handler.remoteDeviceUpdated(upnpService.getRegistry(), register(TV, "dialreceiver"));
        verifySearch();
    }

    @Test
    public void knownDeviceOfTheTvAnnouncedAgainDoesNotSearchAgain() throws Exception {
        RemoteDevice device = register(TV, "dialreceiver");
        handler.remoteDeviceUpdated(upnpService.getRegistry(), device);
        verifySearch();
        handler.remoteDeviceUpdated(upnpService.getRegistry(), device);
        verify(upnpService.getControlPoint(), after(3000).times(1)).search(any(), anyInt());
    }

    @Test
    public void knownDeviceOfTheTvAnnouncedAfterPowerOnSearchesAgain() throws Exception {
        RemoteDevice device = register(TV, "dialreceiver");
        handler.remoteDeviceUpdated(upnpService.getRegistry(), device);
        verifySearch();
        handler.handleCommand(SamsungTvBindingConstants.POWER, OnOffType.ON);
        handler.remoteDeviceUpdated(upnpService.getRegistry(), device);
        verify(upnpService.getControlPoint(), timeout(10000).times(2)).search(any(), anyInt());
    }

    @Test
    public void otherDeviceOfTheTvSearchesForTheMediaRenderer() throws Exception {
        add(TV, "dialreceiver");
        verifySearch();
    }

    @Test
    public void startWithOnlyAnotherDeviceOfTheTvSearchesForTheMediaRenderer() throws Exception {
        register(TV, "dialreceiver");
        handler.initialize();
        verifySearch();
    }

    @Test
    public void onlyTheMediaRendererOfTheTvCounts() throws Exception {
        register(TV, "dialreceiver");
        register(OTHER_HOST, "MediaRenderer");
        assertTrue(handler.isMediaRendererMissing());
        register(TV, "MediaRenderer");
        assertFalse(handler.isMediaRendererMissing());
    }

    @Test
    public void mediaRendererIsNotMissingWhileOnlyAnotherHostIsRegistered() throws Exception {
        add(OTHER_HOST, "dialreceiver");
        assertFalse(handler.isMediaRendererMissing());
    }

    @Test
    public void mediaRendererIsNotMissingAfterDispose() throws Exception {
        add(TV, "dialreceiver");
        assertTrue(handler.isMediaRendererMissing());
        handler.dispose();
        assertFalse(handler.isMediaRendererMissing());
    }
}
