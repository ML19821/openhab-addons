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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.openhab.binding.freeathome.internal.FreeAtHomeBindingConstants.BRIDGE_TYPE_UID;
import static org.openhab.binding.freeathome.internal.FreeAtHomeBindingConstants.DEVICE_TYPE_UID;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import javax.xml.xpath.XPathFactory;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.openhab.binding.freeathome.internal.datamodel.FreeAtHomeDatapointGroup;
import org.openhab.binding.freeathome.internal.datamodel.FreeAtHomeDeviceChannel;
import org.openhab.binding.freeathome.internal.datamodel.FreeAtHomeDeviceDescription;
import org.openhab.binding.freeathome.internal.type.FreeAtHomeChannelTypeProvider;
import org.openhab.binding.freeathome.internal.util.FreeAtHomeHttpCommunicationException;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.i18n.LocaleProvider;
import org.openhab.core.i18n.TranslationProvider;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.StopMoveType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.Channel;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusInfo;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.ThingHandlerCallback;
import org.openhab.core.thing.binding.builder.ChannelBuilder;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.openhab.core.thing.type.AutoUpdatePolicy;
import org.openhab.core.thing.type.ChannelTypeUID;
import org.openhab.core.types.Command;
import org.openhab.core.types.RefreshType;
import org.xml.sax.InputSource;

import com.google.gson.JsonParser;

/**
 * Tests that ON starts a scene, and nothing else does.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
public class FreeAtHomeDeviceHandlerSceneStartTest {

    private static final ThingUID BRIDGE_UID = new ThingUID(BRIDGE_TYPE_UID, "bridge");
    private static final ThingUID DEVICE_UID = new ThingUID(DEVICE_TYPE_UID, "scene");
    private static final String SCENE_ID = "FFFF48000004";
    private static final String OTHER_SCENE_ID = "FFFF48000001";
    private static final String OTHER_DEVICE_ID = "ABB700000004";
    private static final ChannelUID SCENE_CHANNEL = new ChannelUID(DEVICE_UID, "ch0000", "scene-control");
    private static final ChannelTypeUID READ_ONLY_TYPE = new ChannelTypeUID("freeathome", "boolean-ro");
    private static final ChannelTypeUID COMMAND_TYPE = new ChannelTypeUID("freeathome", "scene-control");

    private @NonNullByDefault({}) Bridge bridge;
    private @NonNullByDefault({}) FreeAtHomeBridgeHandler bridgeHandler;
    private @NonNullByDefault({}) LocaleProvider localeProvider;
    private @NonNullByDefault({}) FreeAtHomeChannelTypeProvider channelTypeProvider;
    private @NonNullByDefault({}) TranslationProvider i18nProvider;
    private @NonNullByDefault({}) ThingHandlerCallback callback;
    private @NonNullByDefault({}) FreeAtHomeDeviceHandler handler;
    private String interfaceType = "";

    @BeforeEach
    public void setUp() {
        bridgeHandler = mock(FreeAtHomeBridgeHandler.class);

        bridge = mock(Bridge.class);
        when(bridge.getStatus()).thenReturn(ThingStatus.ONLINE);
        when(bridge.getHandler()).thenReturn(bridgeHandler);

        callback = mock(ThingHandlerCallback.class);
        when(callback.getBridge(BRIDGE_UID)).thenReturn(bridge);

        localeProvider = mock(LocaleProvider.class);
        when(localeProvider.getLocale()).thenReturn(Locale.GERMAN);

        channelTypeProvider = mock(FreeAtHomeChannelTypeProvider.class);
        i18nProvider = mock(TranslationProvider.class);
    }

    private void initializeScene(String functionId, List<Channel> existingChannels)
            throws FreeAtHomeHttpCommunicationException {
        initializeDevice(SCENE_ID, functionId, existingChannels);
    }

    private void initializeDevice(String deviceId, String functionId, List<Channel> existingChannels)
            throws FreeAtHomeHttpCommunicationException {
        initializeDevice(deviceId, createDescription(deviceId, functionId, "odp0000"), existingChannels);
    }

    private void initializeDevice(String deviceId, FreeAtHomeDeviceDescription description,
            List<Channel> existingChannels) throws FreeAtHomeHttpCommunicationException {
        when(bridgeHandler.getFreeatHomeDeviceDescription(deviceId)).thenReturn(description);

        Thing thing = ThingBuilder.create(DEVICE_TYPE_UID, DEVICE_UID).withBridge(BRIDGE_UID)
                .withConfiguration(new Configuration(Map.of("deviceId", deviceId))).withChannels(existingChannels)
                .build();

        handler = new FreeAtHomeDeviceHandler(thing, channelTypeProvider, i18nProvider, localeProvider);
        handler.setCallback(callback);
        handler.initializeDevice(handler.currentInitializationGeneration());
    }

    private FreeAtHomeDeviceDescription createDescription(String deviceId, String functionId, String datapointId) {
        return new FreeAtHomeDeviceDescription(JsonParser.parseString("""
                { "%s": { "displayName": "Morning", "interface": "%s", "channels": { "ch0000": { "functionID": "%s",
                "displayName": "Morning", "inputs": {}, "outputs": { "%s": { "pairingID": 4 } } } } } }
                """.formatted(deviceId, interfaceType, functionId, datapointId)).getAsJsonObject(), deviceId);
    }

    private Channel sceneChannel() {
        Channel channel = handler.getThing().getChannel(SCENE_CHANNEL);
        assertNotNull(channel);
        return channel;
    }

    @SuppressWarnings("null")
    private ThingStatus lastStatus() {
        ArgumentCaptor<ThingStatusInfo> status = ArgumentCaptor.forClass(ThingStatusInfo.class);
        verify(callback, atLeastOnce()).statusUpdated(any(), status.capture());
        return status.getValue().getStatus();
    }

    @SuppressWarnings("null")
    private void verifyStarted(int count) throws FreeAtHomeHttpCommunicationException {
        verify(bridgeHandler, times(count)).setDatapoint(SCENE_ID, "ch0000", "odp0000", "1");
        verify(bridgeHandler, times(count)).setDatapoint(any(), any(), any(), any());
    }

    @SuppressWarnings("null")
    private void verifyNothingWritten() throws FreeAtHomeHttpCommunicationException {
        verify(bridgeHandler, never()).setDatapoint(any(), any(), any(), any());
    }

    @SuppressWarnings("null")
    private void verifyNoStatePublished() {
        verify(callback, never()).stateUpdated(eq(SCENE_CHANNEL), any());
    }

    @ParameterizedTest
    @ValueSource(strings = { "4800", "4801", "4804" })
    public void everyOnStartsTheSceneWithoutAState(String functionId) throws FreeAtHomeHttpCommunicationException {
        initializeScene(functionId, List.of());

        handler.handleCommand(SCENE_CHANNEL, OnOffType.ON);
        handler.handleCommand(SCENE_CHANNEL, OnOffType.ON);

        verifyStarted(2);
        verifyNoStatePublished();
    }

    private static Stream<Command> commandsOtherThanOn() {
        return Stream.of(OnOffType.OFF, StopMoveType.STOP, new DecimalType(1), new StringType("ON"));
    }

    @ParameterizedTest
    @MethodSource("commandsOtherThanOn")
    public void otherCommandsAreIgnored(Command command) throws FreeAtHomeHttpCommunicationException {
        initializeScene("4800", List.of());

        handler.handleCommand(SCENE_CHANNEL, command);

        verifyNothingWritten();
        verifyNoStatePublished();
    }

    @Test
    public void nextOnStartsTheSceneAfterAFailedStart() throws FreeAtHomeHttpCommunicationException {
        initializeScene("4800", List.of());
        when(bridgeHandler.setDatapoint(SCENE_ID, "ch0000", "odp0000", "1"))
                .thenThrow(new FreeAtHomeHttpCommunicationException(404, "Not Found")).thenReturn(true);

        handler.handleCommand(SCENE_CHANNEL, OnOffType.ON);
        assertEquals(ThingStatus.OFFLINE, lastStatus());

        handler.handleCommand(SCENE_CHANNEL, OnOffType.ON);
        assertEquals(ThingStatus.ONLINE, lastStatus());
        verifyStarted(2);
    }

    @Test
    public void refreshReportsOffWhateverTheSysApStores() throws FreeAtHomeHttpCommunicationException {
        when(bridgeHandler.getDatapoint(SCENE_ID, "ch0000", "odp0000")).thenReturn("1");
        initializeScene("4800", List.of());

        handler.handleCommand(SCENE_CHANNEL, RefreshType.REFRESH);

        verify(callback).stateUpdated(SCENE_CHANNEL, OnOffType.OFF);
        verifyNothingWritten();
    }

    @Test
    public void newSceneGetsAChannelThatTakesCommands() throws FreeAtHomeHttpCommunicationException {
        initializeScene("4800", List.of());

        assertEquals(COMMAND_TYPE, sceneChannel().getChannelTypeUID());
        assertEquals(AutoUpdatePolicy.VETO, sceneChannel().getAutoUpdatePolicy());
    }

    @Test
    @SuppressWarnings("null")
    public void readOnlyChannelOfAnExistingSceneTakesCommandsAfterOneUpdate()
            throws FreeAtHomeHttpCommunicationException {
        when(i18nProvider.getText(any(), eq("channel-type.freeathome.scene-control.description"), any(), any()))
                .thenReturn("ON starts the scene");
        Channel storedChannel = ChannelBuilder.create(SCENE_CHANNEL, "Switch").withType(READ_ONLY_TYPE)
                .withLabel("My label").withProperties(Map.of("output", "odp0000", "note", "kept"))
                .withAutoUpdatePolicy(AutoUpdatePolicy.VETO).build();
        initializeScene("4800", List.of(storedChannel));
        handler.initializeDevice(handler.currentInitializationGeneration());

        handler.handleCommand(SCENE_CHANNEL, OnOffType.ON);

        assertEquals(1, handler.getThing().getChannels().size());
        assertEquals(COMMAND_TYPE, sceneChannel().getChannelTypeUID());
        assertEquals("My label", sceneChannel().getLabel());
        assertEquals("(Morning) ON starts the scene", sceneChannel().getDescription());
        assertEquals("Switch", sceneChannel().getAcceptedItemType());
        assertEquals(Map.of("input", "odp0000", "output", "odp0000", "note", "kept"), sceneChannel().getProperties());
        assertEquals(AutoUpdatePolicy.VETO, sceneChannel().getAutoUpdatePolicy());
        verify(callback).thingUpdated(any());
        verifyStarted(1);
    }

    @Test
    public void channelTypeHasTheVetoPolicy() throws Exception {
        try (InputStream channelTypes = getClass().getResourceAsStream("/OH-INF/thing/channel-types.xml")) {
            assertEquals("veto", XPathFactory.newInstance().newXPath().evaluate(
                    "//*[@id='scene-control']/*[local-name()='autoUpdatePolicy']", new InputSource(channelTypes)));
        }
    }

    @Test
    @SuppressWarnings("null")
    public void channelWithoutAPolicyIsNotUpdatedAgain() throws FreeAtHomeHttpCommunicationException {
        initializeScene("4800", List.of(ChannelBuilder.create(SCENE_CHANNEL, "Switch").withType(COMMAND_TYPE).build()));

        verify(callback, never()).thingUpdated(any());
    }

    @Test
    public void updateKeepsTheOrderOfTheChannelsAndAChosenPolicy() throws FreeAtHomeHttpCommunicationException {
        ChannelUID nextChannel = new ChannelUID(DEVICE_UID, "ch0001", "scene-control");
        initializeScene("4800",
                List.of(ChannelBuilder.create(SCENE_CHANNEL, "Switch").withType(READ_ONLY_TYPE)
                        .withAutoUpdatePolicy(AutoUpdatePolicy.RECOMMEND).build(),
                        ChannelBuilder.create(nextChannel, "Switch").withType(READ_ONLY_TYPE).build()));

        assertEquals(List.of(SCENE_CHANNEL, nextChannel),
                handler.getThing().getChannels().stream().map(Channel::getUID).toList());
        assertEquals(COMMAND_TYPE, sceneChannel().getChannelTypeUID());
        assertEquals(AutoUpdatePolicy.RECOMMEND, sceneChannel().getAutoUpdatePolicy());
    }

    @Test
    @SuppressWarnings("null")
    public void reconfigurationDoesNotRedirectAStartToAnotherScene() throws FreeAtHomeHttpCommunicationException {
        FreeAtHomeDeviceDescription scene = spy(createDescription(SCENE_ID, "4800", "odp0000"));
        FreeAtHomeDeviceChannel channel = spy(scene.getChannel(0));
        FreeAtHomeDatapointGroup group = spy(channel.getDatapointGroup(0));
        doReturn(channel).when(scene).getChannel(0);
        doReturn(group).when(channel).getDatapointGroup(0);
        initializeDevice(SCENE_ID, scene, List.of());
        FreeAtHomeDeviceDescription otherScene = createDescription(OTHER_SCENE_ID, "4800", "odp0000");
        when(bridgeHandler.getFreeatHomeDeviceDescription(SCENE_ID)).thenReturn(otherScene);
        doAnswer(invocation -> {
            handler.initializeDevice(handler.currentInitializationGeneration());
            return invocation.callRealMethod();
        }).when(group).getInputDatapoint();

        handler.handleCommand(SCENE_CHANNEL, OnOffType.ON);
        handler.handleCommand(SCENE_CHANNEL, OnOffType.ON);

        InOrder starts = inOrder(bridgeHandler);
        starts.verify(bridgeHandler).setDatapoint(SCENE_ID, "ch0000", "odp0000", "1");
        starts.verify(bridgeHandler).setDatapoint(OTHER_SCENE_ID, "ch0000", "odp0000", "1");
    }

    @Test
    public void channelOfASceneBecomesReadOnlyWhenTheThingIsChangedToAnotherDevice()
            throws FreeAtHomeHttpCommunicationException {
        initializeDevice(OTHER_DEVICE_ID, "4800",
                List.of(ChannelBuilder.create(SCENE_CHANNEL, "Switch").withType(COMMAND_TYPE).build()));

        assertEquals(READ_ONLY_TYPE, sceneChannel().getChannelTypeUID());
    }

    @Test
    public void ignoredCommandsLeaveTheStatusUnchanged() throws FreeAtHomeHttpCommunicationException {
        initializeScene("4800", List.of());
        handler.onDeviceRemoved();

        handler.handleCommand(SCENE_CHANNEL, OnOffType.OFF);
        handler.handleCommand(SCENE_CHANNEL, RefreshType.REFRESH);

        assertEquals(ThingStatus.OFFLINE, lastStatus());
    }

    @Test
    public void sceneFunctionOfAnotherDeviceStaysReadOnly() throws FreeAtHomeHttpCommunicationException {
        initializeDevice(OTHER_DEVICE_ID, "4800", List.of());

        handler.handleCommand(SCENE_CHANNEL, OnOffType.ON);
        handler.handleCommand(SCENE_CHANNEL, OnOffType.OFF);

        assertEquals(READ_ONLY_TYPE, sceneChannel().getChannelTypeUID());
        verifyNothingWritten();
    }

    @Test
    public void existingChannelOfAnotherDeviceKeepsItsType() throws FreeAtHomeHttpCommunicationException {
        ChannelTypeUID storedType = new ChannelTypeUID("freeathome", "boolean");
        initializeDevice(OTHER_DEVICE_ID, "4800",
                List.of(ChannelBuilder.create(SCENE_CHANNEL, "Switch").withType(storedType).build()));

        assertEquals(storedType, sceneChannel().getChannelTypeUID());
    }

    @Test
    public void reportedStartOfAVirtualSceneDoesNotStartItAgain() throws FreeAtHomeHttpCommunicationException {
        interfaceType = "vdev:scene";
        initializeScene("4800", List.of());

        handler.handleCommand(SCENE_CHANNEL, OnOffType.ON);
        handler.onDeviceStateChanged(SCENE_ID + "/ch0000/odp0000", "1");

        verifyStarted(1);
        verifyNoStatePublished();
    }

    @Test
    public void startReportedAsOnDoesNotLeaveTheItemOn() throws FreeAtHomeHttpCommunicationException {
        initializeScene("4800", List.of());

        handler.onDeviceStateChanged(SCENE_ID + "/ch0000/odp0000", "1");

        InOrder updates = inOrder(callback);
        updates.verify(callback).stateUpdated(SCENE_CHANNEL, OnOffType.ON);
        updates.verify(callback).stateUpdated(SCENE_CHANNEL, OnOffType.OFF);
        verifyNothingWritten();
    }

    @Test
    public void reportedSceneNumberStillUpdatesTheChannel() throws FreeAtHomeHttpCommunicationException {
        initializeScene("4800", List.of());

        handler.onDeviceStateChanged(SCENE_ID + "/ch0000/odp0000", "2");

        verify(callback).stateUpdated(SCENE_CHANNEL, OnOffType.OFF);
        verifyNothingWritten();
    }
}
