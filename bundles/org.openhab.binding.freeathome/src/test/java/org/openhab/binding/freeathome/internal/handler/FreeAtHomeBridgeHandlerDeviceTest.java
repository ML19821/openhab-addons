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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.concurrent.TimeoutException;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.client.ContentResponse;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.client.Request;
import org.eclipse.jetty.http.HttpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openhab.binding.freeathome.internal.util.FreeAtHomeHttpCommunicationException;
import org.openhab.core.thing.Bridge;

/**
 * Tests what the bridge handler makes of the answers and messages about a single device. Every answer without a
 * description has to end in the exception that makes the device handler ask again.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
public class FreeAtHomeBridgeHandlerDeviceTest {

    private static final String DEVICE_ID = "ABB700000001";

    private final HttpClient httpClient = mock(HttpClient.class);
    private final Request request = mock(Request.class);
    private final FreeAtHomeBridgeHandler bridgeHandler = new FreeAtHomeBridgeHandler(mock(Bridge.class), httpClient);

    @BeforeEach
    public void setUp() {
        when(httpClient.newRequest(endsWith("/" + DEVICE_ID))).thenReturn(request);
        when(request.timeout(anyLong(), any())).thenReturn(request);
    }

    @Test
    public void describedDeviceIsReturned() throws Exception {
        answer(HttpStatus.OK_200, """
                { "00000000-0000-0000-0000-000000000000": { "devices": { "%s": { "displayName": "Lamp" } } } }
                """.formatted(DEVICE_ID));

        assertEquals("Lamp", bridgeHandler.getFreeatHomeDeviceDescription(DEVICE_ID).getDeviceLabel());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = { "404 | Not Found", "503 | <html></html>",
            "503 | { \"00000000-0000-0000-0000-000000000000\": { \"devices\": {} } }", "200 | ``", "200 | {}",
            "200 | { \"00000000-0000-0000-0000-000000000000\": {} }", "200 | { \"00000000-0000" })
    public void answerWithoutDescriptionIsACommunicationError(int status, String content) throws Exception {
        answer(status, content);

        assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getFreeatHomeDeviceDescription(DEVICE_ID));
    }

    @Test
    public void missingAnswerIsACommunicationError() throws Exception {
        when(request.send()).thenThrow(new TimeoutException());

        assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getFreeatHomeDeviceDescription(DEVICE_ID));
    }

    @Test
    public void addedDeviceIsAnnouncedToItsHandlerOnly() {
        FreeAtHomeDeviceHandler deviceHandler = mock(FreeAtHomeDeviceHandler.class);
        FreeAtHomeDeviceHandler otherHandler = mock(FreeAtHomeDeviceHandler.class);
        bridgeHandler.registerDeviceStateListener(DEVICE_ID, deviceHandler);
        bridgeHandler.registerDeviceStateListener("ABB700000002", otherHandler);

        bridgeHandler.onWebSocketText("""
                { "00000000-0000-0000-0000-000000000000": { "datapoints": {}, "devicesRemoved": [],
                "devicesAdded": ["%s", "ABB700000003"] } }
                """.formatted(DEVICE_ID));

        verify(deviceHandler).onDeviceAdded();
        verifyNoMoreInteractions(deviceHandler, otherHandler);
    }

    private void answer(int status, String content) throws Exception {
        ContentResponse response = mock(ContentResponse.class);
        when(response.getStatus()).thenReturn(status);
        when(response.getContentAsString()).thenReturn(content);
        when(request.send()).thenReturn(response);
    }
}
