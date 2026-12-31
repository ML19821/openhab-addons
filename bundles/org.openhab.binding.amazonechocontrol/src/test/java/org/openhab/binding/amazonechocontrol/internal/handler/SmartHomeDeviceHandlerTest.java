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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.openhab.binding.amazonechocontrol.internal.AmazonEchoControlBindingConstants.DEVICE_PROPERTY_ID;
import static org.openhab.binding.amazonechocontrol.internal.AmazonEchoControlBindingConstants.DEVICE_PROPERTY_UNIQUE_ID;
import static org.openhab.binding.amazonechocontrol.internal.AmazonEchoControlBindingConstants.THING_TYPE_ACCOUNT;
import static org.openhab.binding.amazonechocontrol.internal.AmazonEchoControlBindingConstants.THING_TYPE_SMART_HOME_DEVICE;
import static org.openhab.binding.amazonechocontrol.internal.smarthome.Constants.CHANNEL_TYPE_AIR_QUALITY_HUMIDITY;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.openhab.binding.amazonechocontrol.internal.AmazonEchoControlCommandDescriptionProvider;
import org.openhab.binding.amazonechocontrol.internal.AmazonEchoControlStateDescriptionProvider;
import org.openhab.binding.amazonechocontrol.internal.dto.smarthome.JsonSmartHomeCapability;
import org.openhab.binding.amazonechocontrol.internal.dto.smarthome.JsonSmartHomeCapability.Properties;
import org.openhab.binding.amazonechocontrol.internal.dto.smarthome.JsonSmartHomeCapability.Properties.Property;
import org.openhab.binding.amazonechocontrol.internal.dto.smarthome.JsonSmartHomeDevice;
import org.openhab.binding.amazonechocontrol.internal.smarthome.HandlerHumiditySensor;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Channel;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.ThingHandlerCallback;
import org.openhab.core.thing.binding.builder.ChannelBuilder;
import org.openhab.core.thing.binding.builder.ThingBuilder;

import com.google.gson.Gson;

/**
 * Tests for {@link SmartHomeDeviceHandler}.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
@SuppressWarnings("null")
class SmartHomeDeviceHandlerTest {
    private static final ThingUID ACCOUNT = new ThingUID(THING_TYPE_ACCOUNT, "account");
    private static final ThingUID SENSOR = new ThingUID(THING_TYPE_SMART_HOME_DEVICE, ACCOUNT, "sensor");
    private static final ChannelUID HUMIDITY = new ChannelUID(SENSOR, "relativeHumidity");

    private final AccountHandler accountHandler = mock(AccountHandler.class);
    private final ThingHandlerCallback callback = mock(ThingHandlerCallback.class);

    @BeforeEach
    void setUpAccount() {
        Bridge account = mock(Bridge.class);
        when(account.getUID()).thenReturn(ACCOUNT);
        when(account.getHandler()).thenReturn(accountHandler);
        when(accountHandler.getThing()).thenReturn(account);
        when(callback.getBridge(ACCOUNT)).thenReturn(account);
    }

    @Test
    void theThingIsRecognizedByItsAccountAndId() {
        Thing thing = sensorWith(humidityTagged("Humidity"));

        handlerOf(thing).initialize();

        assertEquals("account:AAA_sensor", thing.getProperties().get(DEVICE_PROPERTY_UNIQUE_ID));
    }

    @Test
    void theWrongHumidityTagIsReplacedAndTheRestIsKept() {
        SmartHomeDeviceHandler handler = handlerOf(sensorWith(humidityTagged("Temperature")));

        handler.setDeviceAndUpdateThingState(accountHandler, humiditySensor());

        ArgumentCaptor<Thing> updated = ArgumentCaptor.forClass(Thing.class);
        verify(callback, atLeastOnce()).thingUpdated(updated.capture());
        Channel channel = Objects.requireNonNull(updated.getValue().getChannel(HUMIDITY));
        assertEquals(Set.of("Measurement", "Humidity"), channel.getDefaultTags());
        assertEquals("Bathroom", channel.getLabel());
        assertEquals("Above the tub", channel.getDescription());
        assertEquals(Map.of("key", "value"), channel.getProperties());
        assertEquals("setting", channel.getConfiguration().get("option"));
        verify(callback, never()).createChannelBuilder(any(), any());
    }

    private SmartHomeDeviceHandler handlerOf(Thing thing) {
        SmartHomeDeviceHandler handler = new SmartHomeDeviceHandler(thing, new Gson(),
                mock(AmazonEchoControlCommandDescriptionProvider.class),
                mock(AmazonEchoControlStateDescriptionProvider.class));
        handler.setCallback(callback);
        return handler;
    }

    private static Thing sensorWith(Channel channel) {
        return ThingBuilder.create(THING_TYPE_SMART_HOME_DEVICE, SENSOR).withBridge(ACCOUNT)
                .withConfiguration(new Configuration(Map.of(DEVICE_PROPERTY_ID, "AAA_sensor"))).withChannel(channel)
                .build();
    }

    private static Channel humidityTagged(String property) {
        return ChannelBuilder.create(HUMIDITY, "Number:Dimensionless").withType(CHANNEL_TYPE_AIR_QUALITY_HUMIDITY)
                .withLabel("Bathroom").withDescription("Above the tub").withProperties(Map.of("key", "value"))
                .withConfiguration(new Configuration(Map.of("option", "setting")))
                .withDefaultTags(Set.of("Measurement", property)).build();
    }

    private static JsonSmartHomeDevice humiditySensor() {
        Property property = new Property();
        property.name = "relativeHumidity";
        Properties properties = new Properties();
        properties.supported = List.of(property);
        JsonSmartHomeCapability humidity = new JsonSmartHomeCapability();
        humidity.interfaceName = HandlerHumiditySensor.INTERFACE;
        humidity.properties = properties;
        JsonSmartHomeDevice device = new JsonSmartHomeDevice();
        device.applianceId = "AAA_sensor";
        device.capabilities = List.of(humidity);
        return device;
    }
}
