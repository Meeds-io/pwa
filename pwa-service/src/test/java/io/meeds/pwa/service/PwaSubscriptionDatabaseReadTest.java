/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2026 Meeds Association contact@meeds.io
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 */
package io.meeds.pwa.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import org.exoplatform.commons.api.settings.SettingService;
import org.exoplatform.commons.api.settings.SettingValue;
import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.services.listener.ListenerService;

import io.meeds.pwa.model.DeviceNotificationSetting;
import io.meeds.pwa.model.UserPushSubscription;
import io.meeds.pwa.storage.PwaSubscriptionStorage;
import io.meeds.social.util.JsonUtils;

/**
 * The cache serves only the choice to send a push for a new notification.
 */
@SpringBootTest(classes = {
  PwaSubscriptionService.class,
  PwaSubscriptionStorage.class,
  PwaSubscriptionDatabaseReadTest.CacheConfiguration.class,
})
public class PwaSubscriptionDatabaseReadTest {

  private static final String             JOHN     = "john";

  private static final String             ENDPOINT = "https://push.example.org/send/device";

  /** The stored settings of the user, as the database holds them */
  @SuppressWarnings("rawtypes")
  private final Map<String, SettingValue> devices  = new HashMap<>();

  @MockitoBean
  private SettingService                  settingService;

  @MockitoBean
  private ListenerService                 listenerService;

  @Autowired
  private PwaSubscriptionService          pwaSubscriptionService;

  @Autowired
  private CacheManager                    cacheManager;

  @BeforeEach
  public void setUp() {
    cacheManager.getCache(PwaSubscriptionStorage.CACHE_NAME).clear();
    devices.clear();
    when(settingService.getSettingsByContextAndScope(any(), eq(JOHN), any(), any())).thenAnswer(i -> new HashMap<>(devices));
    doAnswer(i -> {
      devices.put(i.getArgument(2), i.getArgument(3));
      return null;
    }).when(settingService).set(any(), any(), any(), any());
    doAnswer(i -> {
      devices.remove(i.<String> getArgument(2));
      return null;
    }).when(settingService).remove(any(), any(), any());
  }

  @Test
  public void everyOtherReaderSeesADeviceAddedBehindTheCache() throws ObjectNotFoundException {
    readBeforeTheChange();
    UserPushSubscription stored = device("1");
    stored.setNotificationSetting("chat", new DeviceNotificationSetting(false, 15));
    store(stored);

    assertEquals(1, pwaSubscriptionService.getSubscriptions(JOHN).size());
    assertNotNull(pwaSubscriptionService.getSubscription(JOHN, "1"));
    assertNotNull(pwaSubscriptionService.getNotificationSetting(JOHN, "1", "chat"));
    // the cached answer is still the former one
    assertFalse(pwaSubscriptionService.hasCachedSubscription(JOHN));
  }

  @Test
  public void aRegistrationSeesADeviceAddedBehindTheCache() {
    readBeforeTheChange();
    UserPushSubscription stored = device("1");
    stored.setNotificationSetting("chat", new DeviceNotificationSetting(false, 15));
    store(stored);
    when(settingService.get(any(), any(), eq("1"))).thenAnswer(i -> devices.get("1"));

    pwaSubscriptionService.createSubscription(device("2"), JOHN);

    assertEquals(Set.of("2"), devices.keySet());
    assertNotNull(pwaSubscriptionService.getSubscription(JOHN, "2").getNotificationSetting("chat"));
  }

  @Test
  public void aRegistrationSeesADeviceRemovedBehindTheCache() {
    store(device("1"));
    readBeforeTheChange();
    devices.clear();

    pwaSubscriptionService.createSubscription(device("1"), JOHN);

    assertEquals(Set.of("1"), devices.keySet());
  }

  @Test
  public void aSettingIsSavedOnADeviceAddedBehindTheCache() throws ObjectNotFoundException {
    readBeforeTheChange();
    store(device("1"));

    pwaSubscriptionService.saveNotificationSetting(JOHN, "1", "chat", new DeviceNotificationSetting(false, 15));

    assertNotNull(pwaSubscriptionService.getSubscription(JOHN, "1").getNotificationSetting("chat"));
  }

  @Test
  public void aSettingIsNotSavedOnADeviceRemovedBehindTheCache() {
    store(device("1"));
    readBeforeTheChange();
    SettingValue<?> former = devices.remove("1");
    // the single setting read has a cache of its own, which may still hold it
    when(settingService.get(any(), any(), eq("1"))).thenAnswer(i -> former);

    assertThrows(ObjectNotFoundException.class,
                 () -> pwaSubscriptionService.saveNotificationSetting(JOHN,
                                                                      "1",
                                                                      "chat",
                                                                      new DeviceNotificationSetting(false, 15)));
    assertTrue(devices.isEmpty());
  }

  @Test
  public void aDeviceAddedBehindTheCacheIsDeletedWithTheOthers() {
    readBeforeTheChange();
    store(device("1"));
    when(settingService.get(any(), any(), eq("1"))).thenAnswer(i -> devices.get("1"));

    pwaSubscriptionService.deleteAllSubscriptions(JOHN);

    assertTrue(devices.isEmpty());
  }

  /** Asks the cached answer and lists the devices, before a change behind the cache */
  private void readBeforeTheChange() {
    pwaSubscriptionService.hasCachedSubscription(JOHN);
    pwaSubscriptionService.getSubscriptions(JOHN);
  }

  private void store(UserPushSubscription subscription) {
    devices.put(subscription.getId(), SettingValue.create(JsonUtils.toJsonString(subscription)));
  }

  private UserPushSubscription device(String id) {
    UserPushSubscription subscription = new UserPushSubscription();
    subscription.setId(id);
    subscription.setEndpoint(ENDPOINT);
    subscription.setPushDeviceSecret("secret");
    return subscription;
  }

  @Configuration
  @EnableCaching
  static class CacheConfiguration {

    @Bean
    CacheManager cacheManager() {
      return new ConcurrentMapCacheManager(PwaSubscriptionStorage.CACHE_NAME);
    }

  }

}
