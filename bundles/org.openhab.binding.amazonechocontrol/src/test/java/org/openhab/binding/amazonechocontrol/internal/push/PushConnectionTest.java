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
package org.openhab.binding.amazonechocontrol.internal.push;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.both;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.channels.UnresolvedAddressException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.eclipse.jdt.annotation.NonNullByDefault;
import org.eclipse.jetty.http2.ErrorCode;
import org.eclipse.jetty.http2.api.Session;
import org.eclipse.jetty.http2.api.Stream;
import org.eclipse.jetty.http2.client.HTTP2Client;
import org.eclipse.jetty.http2.frames.GoAwayFrame;
import org.eclipse.jetty.util.Promise;
import org.eclipse.jetty.util.ssl.SslContextFactory.Client;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.openhab.binding.amazonechocontrol.internal.push.PushConnection.State;
import org.openhab.core.test.java.JavaTest;

import com.google.gson.Gson;

/**
 * The {@link PushConnectionTest} contains tests for replacing a push session that the server ends or is about to close
 *
 * @author Martin Littkovsky - Initial contribution
 */
@NonNullByDefault
@SuppressWarnings("null") // Mockito's matchers carry no null annotations
public class PushConnectionTest extends JavaTest {
    private static final String REASON = "stream ended";
    private static final GoAwayFrame GO_AWAY = new GoAwayFrame(1, ErrorCode.NO_ERROR.code, null);

    private static final Duration INTERVAL = Duration.ofMinutes(1);

    private final HTTP2Client http2Client = mock(HTTP2Client.class);
    private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    private final Session session = mock(Session.class);
    private final Stream stream = mock(Stream.class);

    @Test
    public void goAwayClosesAnOldSessionRightAway() {
        PushConnection connection = openConnection(Duration.ZERO);

        receiveGoAway(connection);
        ScheduledClose scheduledClose = scheduledClose();
        scheduledClose.task.run();

        assertThat(scheduledClose.delay, is(Duration.ZERO));
        assertClosed(connection);
    }

    @Test
    public void goAwayClosesAYoungSessionAfterTheInterval() {
        PushConnection connection = openConnection(INTERVAL);

        receiveGoAway(connection);
        ScheduledClose scheduledClose = scheduledClose();

        assertThat(scheduledClose.delay, is(both(greaterThan(Duration.ZERO)).and(lessThanOrEqualTo(INTERVAL))));
        assertThat(connection.getState(), is(State.CONNECTED));
        scheduledClose.task.run();
        assertClosed(connection);
    }

    @Test
    public void closingBeforeTheIntervalCancelsTheScheduledClose() {
        ScheduledFuture<?> scheduledClose = mock(ScheduledFuture.class);
        doReturn(scheduledClose).when(scheduler).schedule(any(Runnable.class), anyLong(), any());
        PushConnection connection = openConnection(INTERVAL);
        receiveGoAway(connection);

        connection.close();

        assertClosed(connection);
        verify(scheduledClose).cancel(false);
    }

    @Test
    public void lateEventsOfAReplacedSessionLeaveTheNewOneAlone() {
        PushConnection connection = openConnection(INTERVAL);
        receiveGoAway(connection);
        connection.close();
        Session newSession = mock(Session.class);
        answerConnectWith(newSession);
        connection.open("amazon.de", "token");

        receiveGoAway(connection);
        scheduledClose().task.run();
        connection.onStreamEnded(session.hashCode(), REASON);
        connection.onSessionFailed(session.hashCode());
        connection.onSessionClosed(session.hashCode());

        assertThat(connection.getState(), is(State.CONNECTED));
        verify(newSession, never()).close(anyInt(), any(), any());
    }

    @Test
    public void anEndedStreamIsReplacedRightAway() {
        PushConnection connection = openConnection(Duration.ZERO);

        connection.onStreamEnded(session.hashCode(), REASON);

        assertClosed(connection);
        connection.open("amazon.de", "token");
        assertThat(connection.getState(), is(State.CONNECTED));
    }

    @Test
    public void aStreamThatEndsEarlyIsNotReplacedRightAway() {
        PushConnection connection = openConnection(INTERVAL);

        connection.onStreamEnded(session.hashCode(), REASON);

        connection.open("amazon.de", "token");
        assertClosed(connection);
    }

    @Test
    public void eachEarlyEndDoublesThePause() {
        Duration interval = Duration.ofSeconds(1);
        PushConnection connection = openConnection(interval);
        connection.onStreamEnded(session.hashCode(), REASON);
        openUntilConnected(connection);

        long endedNanos = System.nanoTime();
        connection.onStreamEnded(session.hashCode(), REASON);
        openUntilConnected(connection);

        Duration pause = Duration.ofNanos(System.nanoTime() - endedNanos);
        assertThat(pause, is(greaterThanOrEqualTo(interval.multipliedBy(2))));
    }

    @Test
    public void aSessionThatClosesEarlyIsNotReplacedRightAway() {
        PushConnection connection = openConnection(INTERVAL);

        connection.onSessionClosed(session.hashCode());

        connection.open("amazon.de", "token");
        assertThat(connection.getState(), is(State.CLOSED));
    }

    @Test
    public void aStreamThatFailsToOpenLeavesTheConnectionClosed() {
        PushConnection connection = createConnection(INTERVAL);
        doAnswer(invocation -> {
            invocation.<Promise<Stream>> getArgument(1).failed(new IOException("no stream"));
            return null;
        }).when(session).newStream(any(), any(), any());

        connection.open("amazon.de", "token");

        assertThat(connection.getState(), is(State.CLOSED));
        verify(session).close(anyInt(), any(), any());
    }

    @Test
    public void aFailedConnectIsNotRetriedRightAway() {
        PushConnection connection = createConnection(INTERVAL);
        answerConnectWithFailure();
        connection.open("amazon.de", "token");
        answerConnectWith(session);

        connection.open("amazon.de", "token");

        assertThat(connection.getState(), is(State.CLOSED));
        verify(http2Client).connect(nullable(Client.class), any(), any(), any());
    }

    @Test
    public void repeatedConnectFailuresDoNotExtendThePause() {
        Duration interval = Duration.ofMillis(1);
        PushConnection connection = createConnection(interval);
        answerConnectWithFailure();

        waitForAssert(() -> {
            connection.open("amazon.de", "token");
            verify(http2Client, atLeast(3)).connect(nullable(Client.class), any(), any(), any());
        });

        assertThat(connection.getReconnectPause(), is(interval));
    }

    @Test
    public void closingEndsThePauseAfterAnEarlyEnd() {
        PushConnection connection = openConnection(INTERVAL);
        connection.onStreamEnded(session.hashCode(), REASON);

        connection.close();

        connection.open("amazon.de", "token");
        assertThat(connection.getState(), is(State.CONNECTED));
    }

    @Test
    public void thePauseDoublesUpToTenMinutes() {
        assertThat(PushConnection.longerPause(Duration.ZERO, INTERVAL), is(INTERVAL));
        assertThat(PushConnection.longerPause(INTERVAL, INTERVAL), is(Duration.ofMinutes(2)));
        assertThat(PushConnection.longerPause(Duration.ofMinutes(8), INTERVAL), is(Duration.ofMinutes(10)));
    }

    @Test
    public void aStreamThatEndsWhileOpeningLeavesTheConnectionClosed() {
        PushConnection connection = createConnection(INTERVAL);
        doAnswer(invocation -> {
            connection.onStreamEnded(session.hashCode(), REASON);
            invocation.<Promise<Stream>> getArgument(1).succeeded(stream);
            return null;
        }).when(session).newStream(any(), any(), any());

        connection.open("amazon.de", "token");

        assertClosed(connection);
    }

    private void openUntilConnected(PushConnection connection) {
        waitForAssert(() -> {
            connection.open("amazon.de", "token");
            assertThat(connection.getState(), is(State.CONNECTED));
        });
    }

    private PushConnection openConnection(Duration minReconnectInterval) {
        PushConnection connection = createConnection(minReconnectInterval);
        when(session.getStreams()).thenReturn(List.of(stream));
        when(stream.getAttribute(any())).thenReturn(session);
        connection.open("amazon.de", "token");
        assertThat(connection.getState(), is(State.CONNECTED));
        return connection;
    }

    private PushConnection createConnection(Duration minReconnectInterval) {
        answerConnectWith(session);
        return new PushConnection(http2Client, new Gson(), mock(PushConnection.Listener.class), scheduler,
                minReconnectInterval);
    }

    private void answerConnectWith(Session newSession) {
        doAnswer(invocation -> {
            invocation.<Promise<Session>> getArgument(3).succeeded(newSession);
            return null;
        }).when(http2Client).connect(nullable(Client.class), any(), any(), any());
        doAnswer(invocation -> {
            invocation.<Promise<Stream>> getArgument(1).succeeded(stream);
            return null;
        }).when(newSession).newStream(any(), any(), any());
    }

    private void answerConnectWithFailure() {
        doAnswer(invocation -> {
            invocation.<Promise<Session>> getArgument(3).failed(new UnresolvedAddressException());
            return null;
        }).when(http2Client).connect(nullable(Client.class), any(), any(), any());
    }

    private void receiveGoAway(PushConnection connection) {
        when(session.isClosed()).thenReturn(true);
        new PushSessionHandler(connection).onGoAway(session, GO_AWAY);
    }

    private ScheduledClose scheduledClose() {
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        ArgumentCaptor<Long> delay = ArgumentCaptor.forClass(Long.class);
        verify(scheduler).schedule(task.capture(), delay.capture(), eq(TimeUnit.NANOSECONDS));
        return new ScheduledClose(task.getValue(), Duration.ofNanos(delay.getValue()));
    }

    private void assertClosed(PushConnection connection) {
        assertThat(connection.getState(), is(State.CLOSED));
        verify(stream).reset(any(), any());
        verify(session).close(anyInt(), any(), any());
    }

    private record ScheduledClose(Runnable task, Duration delay) {
    }
}
