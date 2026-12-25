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
package org.openhab.binding.freeathome.internal.handler;

import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.openhab.binding.freeathome.internal.FreeAtHomeBindingConstants.BRIDGE_TYPE_UID;
import static org.openhab.binding.freeathome.internal.FreeAtHomeBindingConstants.DEVICE_TYPE_UID;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.client.HttpClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openhab.binding.freeathome.internal.datamodel.FreeAtHomeDeviceDescription;
import org.openhab.binding.freeathome.internal.type.FreeAtHomeChannelTypeProvider;
import org.openhab.binding.freeathome.internal.util.FreeAtHomeHttpCommunicationException;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.i18n.LocaleProvider;
import org.openhab.core.i18n.TranslationProvider;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.ThingHandlerCallback;
import org.openhab.core.thing.binding.builder.ChannelBuilder;

import com.google.gson.JsonParser;

/**
 * Tests that the thing status follows the unresponsive flag of the device in free@home.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
public class FreeAtHomeDeviceHandlerUnresponsiveTest {

    private static final ThingUID BRIDGE_UID = new ThingUID(BRIDGE_TYPE_UID, "bridge");
    private static final ThingUID DEVICE_UID = new ThingUID(DEVICE_TYPE_UID, "switch");
    private static final String DEVICE_ID = "ABB700000001";
    private static final ChannelUID SWITCH_CHANNEL = new ChannelUID(DEVICE_UID, "ch0000", "switch-on-off");
    private static final ThingStatusInfo ONLINE = new ThingStatusInfo(ThingStatus.ONLINE, ThingStatusDetail.NONE, null);
    private static final ThingStatusInfo UNRESPONSIVE = new ThingStatusInfo(ThingStatus.OFFLINE,
            ThingStatusDetail.COMMUNICATION_ERROR, "@text/comm-error.device-unresponsive");

    private @NonNullByDefault({}) Thing thing;
    private @NonNullByDefault({}) Bridge bridge;
    private @NonNullByDefault({}) FreeAtHomeBridgeHandler bridgeHandler;
    private @NonNullByDefault({}) FreeAtHomeBridgeHandler eventSource;
    private @NonNullByDefault({}) ThingHandlerCallback callback;
    private @NonNullByDefault({}) FreeAtHomeDeviceHandler handler;

    @BeforeEach
    @SuppressWarnings("null")
    public void setUp() {
        thing = mock(Thing.class);
        when(thing.getUID()).thenReturn(DEVICE_UID);
        when(thing.getThingTypeUID()).thenReturn(DEVICE_TYPE_UID);
        when(thing.getBridgeUID()).thenReturn(BRIDGE_UID);
        when(thing.getConfiguration()).thenReturn(new Configuration(Map.of("deviceId", DEVICE_ID)));
        when(thing.getStatus()).thenReturn(ThingStatus.UNKNOWN);
        when(thing.getChannels()).thenReturn(List.of(ChannelBuilder.create(SWITCH_CHANNEL).build()));

        bridgeHandler = mock(FreeAtHomeBridgeHandler.class);

        bridge = mock(Bridge.class);
        when(bridge.getUID()).thenReturn(BRIDGE_UID);
        when(bridge.getStatus()).thenReturn(ThingStatus.ONLINE);
        when(bridge.getHandler()).thenReturn(bridgeHandler);

        callback = mock(ThingHandlerCallback.class);
        when(callback.getBridge(BRIDGE_UID)).thenReturn(bridge);
        when(callback.isChannelLinked(SWITCH_CHANNEL)).thenReturn(true);

        LocaleProvider localeProvider = mock(LocaleProvider.class);
        when(localeProvider.getLocale()).thenReturn(Locale.GERMAN);

        handler = new FreeAtHomeDeviceHandler(thing, mock(FreeAtHomeChannelTypeProvider.class),
                mock(TranslationProvider.class), localeProvider);
        handler.setCallback(callback);

        eventSource = new FreeAtHomeBridgeHandler(bridge, mock(HttpClient.class));
        eventSource.registerDeviceStateListener(DEVICE_ID, handler);
    }

    private void initialize(boolean unresponsive) throws FreeAtHomeHttpCommunicationException {
        when(bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000")).thenReturn("1");
        when(bridgeHandler.getFreeatHomeDeviceDescription(DEVICE_ID))
                .thenReturn(new FreeAtHomeDeviceDescription(JsonParser.parseString("""
                        { "%s": { "interface": "RF", "displayName": "Switch", "unresponsive": %b,
                          "channels": { "ch0000": { "functionID": "7", "displayName": "Switch",
                            "inputs": { "idp0000": { "pairingID": 1 } },
                            "outputs": { "odp0000": { "pairingID": 256 } } } } } }
                        """.formatted(DEVICE_ID, unresponsive)).getAsJsonObject(), DEVICE_ID));

        handler.initializeDevice(handler.currentInitializationGeneration());
    }

    private void receiveDeviceUpdate(String properties) {
        eventSource.onWebSocketText("""
                { "00000000-0000-0000-0000-000000000000": {
                    "datapoints": {}, "devices": { "%s": { %s } }, "devicesRemoved": [] } }
                """.formatted(DEVICE_ID, properties));
    }

    @Test
    public void unresponsiveDeviceStaysOfflineAfterInitialization() throws FreeAtHomeHttpCommunicationException {
        initialize(true);

        verify(callback).stateUpdated(SWITCH_CHANNEL, OnOffType.ON);
        verify(callback, atLeastOnce()).statusUpdated(thing, UNRESPONSIVE);
        verify(callback, never()).statusUpdated(thing, ONLINE);

        receiveDeviceUpdate("\"unresponsive\": false");
        verify(callback).statusUpdated(thing, ONLINE);
    }

    @Test
    public void statusFollowsTheEventsOfTheDevice() throws FreeAtHomeHttpCommunicationException {
        initialize(false);
        clearInvocations(callback);

        receiveDeviceUpdate("\"unresponsive\": true");
        verify(callback).statusUpdated(thing, UNRESPONSIVE);

        receiveDeviceUpdate("\"unresponsive\": false");
        verify(callback).statusUpdated(thing, ONLINE);
    }

    @Test
    public void eventsWithoutAChangeDoNotTouchTheStatus() throws FreeAtHomeHttpCommunicationException {
        initialize(false);
        clearInvocations(callback);

        receiveDeviceUpdate("\"unresponsive\": false, \"unresponsiveCounter\": 3");
        receiveDeviceUpdate("\"displayName\": \"Switch\"");
        receiveDeviceUpdate("\"unresponsive\": null");

        verifyNoInteractions(callback);
    }

    @Test
    public void commandReachesAnUnresponsiveDeviceWithoutSettingItOnline() throws FreeAtHomeHttpCommunicationException {
        initialize(true);
        clearInvocations(callback);

        handler.handleCommand(SWITCH_CHANNEL, OnOffType.OFF);

        verify(bridgeHandler).setDatapoint(DEVICE_ID, "ch0000", "idp0000", "0");
        verify(callback).statusUpdated(thing, UNRESPONSIVE);
        verify(callback, never()).statusUpdated(thing, ONLINE);
    }

    @Test
    public void respondingDeviceDoesNotGoOnlineWhileTheBridgeIsOffline() throws FreeAtHomeHttpCommunicationException {
        initialize(true);
        when(bridge.getStatus()).thenReturn(ThingStatus.OFFLINE);

        receiveDeviceUpdate("\"unresponsive\": false");
        verify(callback, never()).statusUpdated(thing, ONLINE);

        when(bridge.getStatus()).thenReturn(ThingStatus.ONLINE);
        initialize(false);
        verify(callback, atLeastOnce()).statusUpdated(thing, ONLINE);
    }

    @Test
    public void deviceGoesOfflineAlsoWhileTheBridgeIsOffline() throws FreeAtHomeHttpCommunicationException {
        initialize(false);
        when(bridge.getStatus()).thenReturn(ThingStatus.OFFLINE);

        receiveDeviceUpdate("\"unresponsive\": true");

        verify(callback).statusUpdated(thing, UNRESPONSIVE);
    }
}
