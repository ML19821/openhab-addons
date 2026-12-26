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
package org.openhab.binding.amazonechocontrol.internal.smarthome;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openhab.binding.amazonechocontrol.internal.handler.SmartHomeDeviceHandler;
import org.openhab.binding.amazonechocontrol.internal.smarthome.InterfaceHandler.UpdateChannelResult;
import org.openhab.core.library.types.OnOffType;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Tests for {@link HandlerEndpointHealth}.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
class HandlerEndpointHealthTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = { //
            "{health: {state: OK}, levelPercentage: 80} | OFF", //
            "{health: {state: CRITICAL}, levelPercentage: 5} | ON", //
            "{levelPercentage: 80} | OFF", //
            "{levelPercentage: 5} | ON" })
    @SuppressWarnings("null")
    void lowBatteryIsOnOnlyWhenTheBatteryIsLow(String battery, OnOffType lowBattery) {
        SmartHomeDeviceHandler deviceHandler = mock(SmartHomeDeviceHandler.class);
        JsonObject state = new JsonObject();
        state.addProperty("name", "batteryState");
        state.add("value", JsonParser.parseString(battery));

        new HandlerEndpointHealth(deviceHandler).updateChannels(HandlerEndpointHealth.INTERFACE, List.of(state),
                new UpdateChannelResult());

        verify(deviceHandler).updateState("lowBattery", lowBattery);
    }
}
