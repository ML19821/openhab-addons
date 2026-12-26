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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.client.AuthenticationStore;
import org.eclipse.jetty.client.ContentResponse;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.client.HttpResponseException;
import org.eclipse.jetty.client.Request;
import org.eclipse.jetty.client.Response;
import org.eclipse.jetty.client.Result;
import org.eclipse.jetty.http.HttpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.openhab.binding.freeathome.internal.util.FreeAtHomeHttpCommunicationException;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.binding.ThingHandlerCallback;

/**
 * Tests what the bridge handler makes of the answers and messages about a single device. Every answer without a
 * description has to end in the exception that makes the device handler ask again.
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class FreeAtHomeBridgeHandlerDeviceTest {

    private static final String DEVICE_ID = "ABB700000001";

    private @Mock @NonNullByDefault({}) Bridge bridge;
    private @Mock @NonNullByDefault({}) HttpClient httpClient;
    private @Mock @NonNullByDefault({}) Request request;
    private @Mock @NonNullByDefault({}) ContentResponse response;
    private @Mock @NonNullByDefault({}) AuthenticationStore authenticationStore;
    private @Mock @NonNullByDefault({}) Request sysApCheck;
    private @Mock @NonNullByDefault({}) ContentResponse acceptance;
    private @Mock @NonNullByDefault({}) ThingHandlerCallback callback;
    private @Mock @NonNullByDefault({}) FreeAtHomeDeviceHandler deviceHandler;
    private @Mock @NonNullByDefault({}) FreeAtHomeDeviceHandler otherHandler;
    private @NonNullByDefault({}) FreeAtHomeBridgeHandler bridgeHandler;
    private @NonNullByDefault({}) Result checkResult;

    @BeforeEach
    public void setUp() throws Exception {
        when(httpClient.newRequest(contains("/" + DEVICE_ID))).thenReturn(request);
        when(request.idleTimeout(anyLong(), any())).thenReturn(request);
        when(request.timeout(anyLong(), any())).thenReturn(request);
        when(httpClient.getAuthenticationStore()).thenReturn(authenticationStore);
        when(httpClient.newRequest(contains("devicelist"))).thenReturn(sysApCheck);
        when(sysApCheck.idleTimeout(anyLong(), any())).thenReturn(sysApCheck);
        when(sysApCheck.timeout(anyLong(), any())).thenReturn(sysApCheck);
        doAnswer(invocation -> {
            invocation.getArgument(0, Response.CompleteListener.class).onComplete(checkResult);
            return null;
        }).when(sysApCheck).send(any());
        when(acceptance.getStatus()).thenReturn(HttpStatus.OK_200);
        checkResult = new Result(sysApCheck, acceptance);
        when(bridge.getStatus()).thenReturn(ThingStatus.ONLINE);

        bridgeHandler = new FreeAtHomeBridgeHandler(bridge, httpClient);
        bridgeHandler.setCallback(callback);
    }

    @Test
    public void describedDeviceIsReturned() throws Exception {
        answer(HttpStatus.OK_200, """
                { "00000000-0000-0000-0000-000000000000": { "devices": { "%s": { "displayName": "Lamp" } } } }
                """.formatted(DEVICE_ID));

        assertEquals("Lamp", bridgeHandler.getFreeatHomeDeviceDescription(DEVICE_ID).getDeviceLabel());
        verify(request).idleTimeout(15, TimeUnit.SECONDS);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = { "404 | Not Found", "503 | <html></html>",
            "503 | { \"00000000-0000-0000-0000-000000000000\": { \"devices\": {} } }", "200 | ``", "200 | {}",
            "200 | { \"00000000-0000-0000-0000-000000000000\": {} }",
            "200 | { \"00000000-0000-0000-0000-000000000000\": { \"devices\": {} } }", "200 | { \"00000000-0000" })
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
    public void interruptedValueRequestLeavesTheGatewayOnline() throws Exception {
        when(request.send()).thenThrow(new InterruptedException());

        assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000"));

        assertTrue(Thread.interrupted(), "The interrupt must stay visible to the caller");
        verify(callback, never()).statusUpdated(any(), any());
    }

    @ParameterizedTest
    @MethodSource("requestsForASingleValue")
    @SuppressWarnings("null")
    public void unansweredRequestForAValueLeavesTheGatewayOnline(ValueRequest valueRequest) throws Exception {
        when(request.send()).thenThrow(new TimeoutException());

        FreeAtHomeHttpCommunicationException failure = assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> valueRequest.sendTo(bridgeHandler));

        assertFalse(failure.hasHttpStatus());
        verify(request).idleTimeout(15, TimeUnit.SECONDS);
        verify(request).timeout(60, TimeUnit.SECONDS);
        verify(sysApCheck).send(any());
        verify(callback, never()).statusUpdated(any(), any());
    }

    @ParameterizedTest
    @MethodSource("requestsForASingleValue")
    @SuppressWarnings("null")
    public void sysApThatAnswersNothingTakesTheGatewayOffline(ValueRequest valueRequest) throws Exception {
        TimeoutException unanswered = new TimeoutException("Idle timeout expired");
        when(request.send()).thenThrow(new ExecutionException(unanswered));
        checkResult = new Result(sysApCheck, response, unanswered);

        FreeAtHomeHttpCommunicationException failure = assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> valueRequest.sendTo(bridgeHandler));

        assertFalse(failure.hasHttpStatus());
        verify(callback).statusUpdated(any(), argThat(info -> info.getStatus() == ThingStatus.OFFLINE
                && "@text/comm-error.http-wrongpass-or-ip".equals(info.getDescription())));
    }

    @ParameterizedTest
    @MethodSource("requestsForASingleValue")
    @SuppressWarnings("null")
    public void rejectedCredentialsTakeTheGatewayOffline(ValueRequest valueRequest) throws Exception {
        rejectTheValue();
        checkResult = new Result(sysApCheck, response, rejection());

        FreeAtHomeHttpCommunicationException failure = assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> valueRequest.sendTo(bridgeHandler));

        assertEquals(HttpStatus.UNAUTHORIZED_401, failure.getErrorCode());
        verify(callback).statusUpdated(any(),
                argThat(info -> info.getStatusDetail() == ThingStatusDetail.CONFIGURATION_ERROR));
    }

    @Test
    @SuppressWarnings("null")
    public void rejectedValueLeavesTheGatewayOnlineWhenTheCredentialsAreAccepted() throws Exception {
        answer(HttpStatus.UNAUTHORIZED_401, "");

        FreeAtHomeHttpCommunicationException failure = assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000"));

        assertEquals(HttpStatus.UNAUTHORIZED_401, failure.getErrorCode());
        verify(sysApCheck).send(any());
        verify(callback, never()).statusUpdated(any(), any());
    }

    @Test
    @SuppressWarnings("null")
    public void sysApThatAnswersTheCheckWithAnErrorLeavesTheGatewayOnline() throws Exception {
        when(request.send()).thenThrow(new TimeoutException());
        when(acceptance.getStatus()).thenReturn(HttpStatus.SERVICE_UNAVAILABLE_503);

        assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000"));

        verify(sysApCheck).send(any());
        verify(callback, never()).statusUpdated(any(), any());
    }

    @Test
    public void refusedValueCausesNoCheck() throws Exception {
        answer(HttpStatus.NOT_FOUND_404, "");

        assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000"));

        verify(sysApCheck, never()).send(any());
    }

    @Test
    public void failedRequestCausesNoCheckWhileTheGatewayIsOffline() throws Exception {
        when(bridge.getStatus()).thenReturn(ThingStatus.OFFLINE);
        when(request.send()).thenThrow(new TimeoutException());

        assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000"));

        verify(sysApCheck, never()).send(any());
    }

    @Test
    public void failuresDuringACheckCauseNoFurtherCheck() throws Exception {
        when(request.send()).thenThrow(new TimeoutException());
        doAnswer(invocation -> {
            assertThrows(FreeAtHomeHttpCommunicationException.class,
                    () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0001", "odp0000"));
            invocation.getArgument(0, Response.CompleteListener.class).onComplete(checkResult);
            return null;
        }).when(sysApCheck).send(any());

        assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000"));
        verify(sysApCheck, times(1)).send(any());
        assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000"));

        verify(sysApCheck, times(2)).send(any());
    }

    @Test
    @SuppressWarnings("null")
    public void failedCheckIsNotReportedAfterDispose() throws Exception {
        rejectTheValue();
        checkResult = new Result(sysApCheck, response, rejection());
        doAnswer(invocation -> {
            bridgeHandler.dispose();
            invocation.getArgument(0, Response.CompleteListener.class).onComplete(checkResult);
            return null;
        }).when(sysApCheck).send(any());

        assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000"));

        verify(callback, never()).statusUpdated(any(), any());
    }

    private void rejectTheValue() throws Exception {
        when(response.getStatus()).thenReturn(HttpStatus.UNAUTHORIZED_401);
        when(request.send()).thenThrow(new ExecutionException(rejection()));
    }

    private HttpResponseException rejection() {
        return new HttpResponseException("No challenge", response);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "[]", "{}", "{ \"00000000-0000-0000-0000-000000000000\": {} }",
            "{ \"00000000-0000-0000-0000-000000000000\": { \"values\": [] } }",
            "{ \"00000000-0000-0000-0000-000000000000\": { \"values\": [null] } }", "{ \"00000000-0000" })
    public void answerWithoutAValueCountsAsAnswered(String content) throws Exception {
        answer(HttpStatus.OK_200, content);

        FreeAtHomeHttpCommunicationException failure = assertThrows(FreeAtHomeHttpCommunicationException.class,
                () -> bridgeHandler.getDatapoint(DEVICE_ID, "ch0000", "odp0000"));

        assertTrue(failure.hasHttpStatus());
    }

    static List<ValueRequest> requestsForASingleValue() {
        return List.of(gateway -> gateway.getDatapoint(DEVICE_ID, "ch0000", "odp0000"),
                gateway -> gateway.setDatapoint(DEVICE_ID, "ch0000", "idp0000", "1"));
    }

    @FunctionalInterface
    interface ValueRequest {
        void sendTo(FreeAtHomeBridgeHandler gateway) throws FreeAtHomeHttpCommunicationException;
    }

    @Test
    public void unansweredRequestForTheDeviceListEnds() throws Exception {
        when(httpClient.newRequest(contains("devicelist"))).thenReturn(request);
        when(request.send()).thenThrow(new TimeoutException());

        assertThrows(FreeAtHomeHttpCommunicationException.class, () -> bridgeHandler.getDeviceDeviceList());

        verify(request).timeout(60, TimeUnit.SECONDS);
    }

    @Test
    public void addedDeviceIsAnnouncedToItsHandlerOnly() {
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
        when(response.getStatus()).thenReturn(status);
        when(response.getContentAsString()).thenReturn(content);
        when(request.send()).thenReturn(response);
    }
}
