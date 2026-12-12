package ru.mirea.rentalmarketplace.android.net;

import static org.junit.Assert.*;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.mockwebserver.*;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import ru.mirea.rentalmarketplace.android.security.SessionManager;
import ru.mirea.rentalmarketplace.android.security.SessionManagerTest;

public class ApiClientTest {
  private MockWebServer server;
  private SessionManager sessions;
  private ApiClient client;
  private static final String REFRESH =
      "{\"accessToken\":\"test-access-new\",\"refreshToken\":\"test-refresh-new\",\"user\":{\"id\":\"synthetic-user\",\"roles\":[\"RENTER\"]}}";

  @Before
  public void setup() throws Exception {
    server = new MockWebServer();
    server.start();
    sessions = new SessionManager(new SessionManagerTest.MemoryStore());
    sessions.acceptLogin(sessions.beginLogin(), SessionManagerTest.result("old"));
    client = new ApiClient(server.url("/api/").toString(), sessions);
  }

  @After
  public void teardown() throws Exception {
    server.shutdown();
  }

  private MockResponse json(String value) {
    return new MockResponse().setHeader("Content-Type", "application/json").setBody(value);
  }

  @Test
  public void unauthorizedRequestRefreshesOnceAndPreservesCorrelationHeader() throws Exception {
    server.enqueue(new MockResponse().setResponseCode(401));
    server.enqueue(json(REFRESH));
    server.enqueue(json("[]"));
    assertEquals(0, client.execute(client.api.listings(false)).size());
    RecordedRequest first = server.takeRequest();
    RecordedRequest refresh = server.takeRequest();
    RecordedRequest retry = server.takeRequest();
    assertEquals("Bearer test-access-old", first.getHeader("Authorization"));
    assertNotNull(first.getHeader("X-Correlation-ID"));
    assertEquals("/api/auth/refresh", refresh.getPath());
    assertNull(refresh.getHeader("Authorization"));
    assertTrue(refresh.getBody().readUtf8().contains("test-refresh-old"));
    assertEquals("Bearer test-access-new", retry.getHeader("Authorization"));
    assertEquals(first.getHeader("X-Correlation-ID"), retry.getHeader("X-Correlation-ID"));
  }

  @Test
  public void parallelUnauthorizedRequestsRotateOnlyOnce() throws Exception {
    AtomicInteger refreshes = new AtomicInteger();
    CountDownLatch oldRequests = new CountDownLatch(2);
    server.setDispatcher(
        new Dispatcher() {
          @Override
          public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
            if (request.getPath().equals("/api/auth/refresh")) {
              refreshes.incrementAndGet();
              return json(REFRESH);
            }
            if ("Bearer test-access-old".equals(request.getHeader("Authorization"))) {
              oldRequests.countDown();
              if (!oldRequests.await(5, TimeUnit.SECONDS))
                return new MockResponse().setResponseCode(500);
              return new MockResponse().setResponseCode(401);
            }
            return json("[]");
          }
        });
    ExecutorService workers = Executors.newFixedThreadPool(2);
    try {
      Future<?> first =
          workers.submit(
              () -> {
                try {
                  client.execute(client.api.listings(false));
                } catch (Exception e) {
                  throw new RuntimeException(e);
                }
              });
      Future<?> second =
          workers.submit(
              () -> {
                try {
                  client.execute(client.api.listings(false));
                } catch (Exception e) {
                  throw new RuntimeException(e);
                }
              });
      first.get(10, TimeUnit.SECONDS);
      second.get(10, TimeUnit.SECONDS);
      assertEquals(1, refreshes.get());
    } finally {
      workers.shutdownNow();
    }
  }

  @Test
  public void secondUnauthorizedResponseDoesNotLoop() throws Exception {
    server.enqueue(new MockResponse().setResponseCode(401));
    server.enqueue(json(REFRESH));
    server.enqueue(new MockResponse().setResponseCode(401));
    assertThrows(ApiException.class, () -> client.execute(client.api.listings(false)));
    assertEquals(3, server.getRequestCount());
  }

  @Test
  public void rejectedRefreshClearsSession() throws Exception {
    server.enqueue(new MockResponse().setResponseCode(401));
    server.enqueue(new MockResponse().setResponseCode(401));
    assertThrows(ApiException.class, () -> client.execute(client.api.listings(false)));
    assertNull(sessions.snapshot().user);
    assertNull(sessions.snapshot().refreshToken);
  }

  @Test
  public void queuedWorkCannotRunUnderANewerLogin() throws Exception {
    long oldGeneration = sessions.snapshot().generation;
    sessions.acceptLogin(sessions.beginLogin(), SessionManagerTest.result("different-login"));
    assertThrows(
        java.io.IOException.class,
        () ->
            client.withSession(
                oldGeneration, () -> client.execute(client.api.archive("synthetic-request"))));
    assertEquals(0, server.getRequestCount());
  }

  @Test
  public void aLaterRequestInOneJobCannotUseADifferentSession() throws Exception {
    long generation = sessions.snapshot().generation;
    server.enqueue(json("[]"));
    assertThrows(
        java.io.IOException.class,
        () ->
            client.withSession(
                generation,
                () -> {
                  client.execute(client.api.listings(false));
                  sessions.acceptLogin(
                      sessions.beginLogin(), SessionManagerTest.result("new-login"));
                  return client.execute(client.api.archive("synthetic-request"));
                }));
    assertEquals(1, server.getRequestCount());
  }

  @Test
  public void initialPasswordRetryReconcilesAnAlreadyCompletedChange() throws Exception {
    server.enqueue(json("{\"id\":\"synthetic-user\",\"passwordChangeRequired\":false}"));
    client.changeInitialPassword("SyntheticPassword42!");
    assertEquals(1, server.getRequestCount());
    assertEquals("/api/auth/me", server.takeRequest().getPath());
  }

  @Test
  public void initialPasswordChecksProfileBeforeWriting() throws Exception {
    server.enqueue(json("{\"id\":\"synthetic-user\",\"passwordChangeRequired\":true}"));
    server.enqueue(new MockResponse().setResponseCode(204));
    client.changeInitialPassword("SyntheticPassword42!");
    assertEquals("/api/auth/me", server.takeRequest().getPath());
    assertEquals("/api/auth/change-initial-password", server.takeRequest().getPath());
  }

  @Test
  public void anOldJobCannotLogOutANewerSession() throws Exception {
    long generation = sessions.snapshot().generation;
    assertThrows(
        java.io.IOException.class,
        () ->
            client.withSession(
                generation,
                () -> {
                  sessions.acceptLogin(
                      sessions.beginLogin(), SessionManagerTest.result("new-login"));
                  client.logout();
                  return null;
                }));
    assertEquals("test-access-new-login", sessions.snapshot().accessToken);
    assertEquals(0, server.getRequestCount());
  }

  @Test
  public void loginChallengeUsesNativeAndDoesNotPersistIncompleteSession() throws Exception {
    sessions.clear(sessions.snapshot().generation);
    long generation = sessions.snapshot().generation;
    server.enqueue(json("{\"codeRequired\":true,\"challengeId\":\"synthetic-challenge\"}"));
    assertTrue(
        client.login("fixture@example.invalid", "SyntheticPassword42!", generation).codeRequired);
    RecordedRequest request = server.takeRequest();
    assertEquals("/api/auth/login", request.getPath());
    assertNull(request.getHeader("Authorization"));
    assertTrue(request.getBody().readUtf8().contains("\"clientType\":\"NATIVE\""));
    assertNull(sessions.snapshot().user);
    server.enqueue(json(REFRESH));
    client.verify("synthetic-challenge", "123456", generation);
    assertEquals("/api/auth/2fa/verify", server.takeRequest().getPath());
    assertEquals("test-access-new", sessions.snapshot().accessToken);
  }

  @Test
  public void serverErrorDuringRefreshEndsSession() throws Exception {
    server.enqueue(new MockResponse().setResponseCode(401));
    server.enqueue(new MockResponse().setResponseCode(503));
    assertThrows(ApiException.class, () -> client.execute(client.api.listings(false)));
    assertNull(sessions.snapshot().user);
    assertNull(sessions.snapshot().refreshToken);
    assertFalse(client.restoreSession());
  }

  @Test
  public void disconnectedRefreshEndsSession() throws Exception {
    server.enqueue(json(REFRESH).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY));
    assertFalse(client.restoreSession());
    assertNull(sessions.snapshot().user);
    assertNull(sessions.snapshot().accessToken);
    assertNull(sessions.snapshot().refreshToken);
  }

  @Test
  public void incompleteRefreshBodyEndsSession() throws Exception {
    server.enqueue(json("{}"));
    assertFalse(client.restoreSession());
    assertNull(sessions.snapshot().user);
    assertNull(sessions.snapshot().refreshToken);
  }
}
