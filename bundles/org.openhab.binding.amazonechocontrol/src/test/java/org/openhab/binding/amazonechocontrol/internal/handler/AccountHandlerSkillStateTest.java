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
package org.openhab.binding.amazonechocontrol.internal.handler;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.openhab.binding.amazonechocontrol.internal.AmazonEchoControlBindingConstants.THING_TYPE_ACCOUNT;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.http2.client.HTTP2Client;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openhab.binding.amazonechocontrol.internal.AmazonEchoControlCommandDescriptionProvider;
import org.openhab.binding.amazonechocontrol.internal.ConnectionException;
import org.openhab.binding.amazonechocontrol.internal.connection.Connection;
import org.openhab.binding.amazonechocontrol.internal.connection.LoginData;
import org.openhab.binding.amazonechocontrol.internal.dto.response.SmartHomeTO;
import org.openhab.binding.amazonechocontrol.internal.dto.smarthome.JsonSmartHomeCapability;
import org.openhab.binding.amazonechocontrol.internal.dto.smarthome.JsonSmartHomeDevice;
import org.openhab.binding.amazonechocontrol.internal.dto.smarthome.JsonSmartHomeDevice.DriverIdentity;
import org.openhab.binding.amazonechocontrol.internal.util.HttpRequestBuilder;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.storage.Storage;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.ThingHandlerCallback;

import com.google.gson.Gson;

/**
 * The {@link AccountHandlerSkillStateTest} contains tests for the order in which the states of smart home devices are
 * queried and read
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
public class AccountHandlerSkillStateTest {
    private final JsonSmartHomeDevice skillDevice = device("skillDevice", "SKILL");
    private final JsonSmartHomeDevice directDevice = device("directDevice", "AAA");
    private final Connection connection = mock(Connection.class);
    private @NonNullByDefault({}) AccountHandler accountHandler;

    @BeforeEach
    public void setUp() throws ConnectionException {
        Bridge bridge = mock(Bridge.class);
        when(bridge.getUID()).thenReturn(new ThingUID(THING_TYPE_ACCOUNT, "account1"));
        when(bridge.getConfiguration()).thenReturn(new Configuration());
        @SuppressWarnings("unchecked")
        Storage<String> storage = (Storage<String>) mock(Storage.class);
        accountHandler = new AccountHandler(bridge, storage, new Gson(), mock(HttpClient.class),
                mock(HTTP2Client.class), mock(AmazonEchoControlCommandDescriptionProvider.class));
        accountHandler.setCallback(mock(ThingHandlerCallback.class));
        accountHandler.initialize();

        LoginData loginData = mock(LoginData.class);
        when(loginData.serializeLoginData()).thenReturn("");
        when(connection.getLoginData()).thenReturn(loginData);
        HttpRequestBuilder requestBuilder = requestBuilderAnswering(networkOf(skillDevice, directDevice));
        when(connection.getRequestBuilder()).thenReturn(requestBuilder);
        when(connection.getSmartHomeDeviceStatesJson(any())).thenReturn(Map.of());
        when(connection.isLoggedIn()).thenReturn(true);
        accountHandler.setConnection(connection);

        addThingFor(skillDevice);
        addThingFor(directDevice);
        accountHandler.updateSmartHomeDeviceList(true);
        clearInvocations(connection);
    }

    @AfterEach
    public void tearDown() {
        accountHandler.dispose();
    }

    @Test
    public void testASkillDeviceIsQueriedInOneRoundAndReadInTheNext() throws ConnectionException {
        accountHandler.updateSmartHomeState(null);

        verify(connection).requestDeviceQuery(Set.of(skillDevice));
        verify(connection, never()).getSmartHomeDeviceStatesJson(Set.of(skillDevice));

        accountHandler.updateSmartHomeState(null);

        verify(connection).getSmartHomeDeviceStatesJson(Set.of(skillDevice));
    }

    @Test
    public void testADirectDeviceIsReadAtOnceWithoutAQuery() throws ConnectionException {
        accountHandler.updateSmartHomeState(null);

        verify(connection).getSmartHomeDeviceStatesJson(Set.of(directDevice));
    }

    @Test
    public void testAReadSkillDeviceWaitsForItsPollingInterval() throws ConnectionException {
        accountHandler.updateSmartHomeState(null);
        accountHandler.updateSmartHomeState(null);
        clearInvocations(connection);

        accountHandler.updateSmartHomeState(null);

        verify(connection, never()).getSmartHomeDeviceStatesJson(any());
        verify(connection, never()).requestDeviceQuery(Set.of(skillDevice));
    }

    private void addThingFor(JsonSmartHomeDevice device) {
        SmartHomeDeviceHandler handler = mock(SmartHomeDeviceHandler.class);
        when(handler.getId()).thenReturn(Objects.requireNonNull(device.applianceId));
        accountHandler.addSmartHomeDeviceHandler(handler);
    }

    private static JsonSmartHomeDevice device(String applianceId, String driverNamespace) {
        JsonSmartHomeCapability power = new JsonSmartHomeCapability();
        power.interfaceName = "Alexa.PowerController";
        DriverIdentity driverIdentity = new DriverIdentity();
        driverIdentity.namespace = driverNamespace;
        JsonSmartHomeDevice device = new JsonSmartHomeDevice();
        device.applianceId = applianceId;
        device.capabilities = List.of(power);
        device.driverIdentity = driverIdentity;
        return device;
    }

    private static SmartHomeTO networkOf(JsonSmartHomeDevice... devices) {
        SmartHomeTO network = mock(SmartHomeTO.class);
        when(network.getLegacySmartHomeDevices()).thenReturn(List.of(devices));
        when(network.getEndpointIdsByEntityId()).thenReturn(Map.of());
        return network;
    }

    private static HttpRequestBuilder requestBuilderAnswering(SmartHomeTO network) throws ConnectionException {
        HttpRequestBuilder.Builder request = mock(HttpRequestBuilder.Builder.class);
        when(request.withContent(any())).thenReturn(request);
        when(request.withJson(anyBoolean())).thenReturn(request);
        when(request.syncSend(eq(SmartHomeTO.class))).thenReturn(network);
        HttpRequestBuilder requestBuilder = mock(HttpRequestBuilder.class);
        when(requestBuilder.post(anyString())).thenReturn(request);
        return requestBuilder;
    }
}
