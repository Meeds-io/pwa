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
package io.meeds.pwa.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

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

import io.meeds.pwa.model.UserPushSubscription;
import io.meeds.social.util.JsonUtils;

@SpringBootTest(classes = {
  PwaSubscriptionStorage.class,
  PwaSubscriptionStorageTest.CacheConfiguration.class,
})
public class PwaSubscriptionStorageTest {

  private static final String    JOHN            = "john";

  private static final String    MARY            = "mary";

  private static final String    SUBSCRIPTION_ID = "58269855";

  @MockitoBean
  private SettingService         settingService;

  @Autowired
  private PwaSubscriptionStorage pwaSubscriptionStorage;

  @Autowired
  private CacheManager           cacheManager;

  @BeforeEach
  public void clearCache() {
    cacheManager.getCache(PwaSubscriptionStorage.CACHE_NAME).clear();
  }

  @Test
  public void whetherAUserHasADeviceIsReadOncePerUser() {
    mockSubscriptions(JOHN);

    assertTrue(pwaSubscriptionStorage.hasCachedSubscription(JOHN));
    assertTrue(pwaSubscriptionStorage.hasCachedSubscription(JOHN));

    verifyReads(JOHN, 1);
  }

  @Test
  public void havingNoDeviceIsKeptToo() {
    assertFalse(pwaSubscriptionStorage.hasCachedSubscription(JOHN));
    assertFalse(pwaSubscriptionStorage.hasCachedSubscription(JOHN));

    verifyReads(JOHN, 1);
  }

  @Test
  public void theListOfDevicesIsReadAtEachCall() {
    mockSubscriptions(JOHN);

    assertEquals(1, pwaSubscriptionStorage.get(JOHN).size());
    assertEquals(1, pwaSubscriptionStorage.get(JOHN).size());

    verifyReads(JOHN, 2);
  }

  @Test
  public void aSaveIsReadBack() {
    assertFalse(pwaSubscriptionStorage.hasCachedSubscription(JOHN));
    pwaSubscriptionStorage.hasCachedSubscription(MARY);

    pwaSubscriptionStorage.save(newSubscription(), JOHN);
    mockSubscriptions(JOHN);
    assertTrue(pwaSubscriptionStorage.hasCachedSubscription(JOHN));
    pwaSubscriptionStorage.hasCachedSubscription(MARY);

    verifyReads(JOHN, 2);
    verifyReads(MARY, 1);
  }

  @Test
  public void aDeletionIsReadBack() {
    mockSubscriptions(JOHN);
    doReturn(SettingValue.create(JsonUtils.toJsonString(newSubscription()))).when(settingService)
                                                                            .get(any(), any(), eq(SUBSCRIPTION_ID));
    assertTrue(pwaSubscriptionStorage.hasCachedSubscription(JOHN));

    pwaSubscriptionStorage.delete(SUBSCRIPTION_ID, JOHN);
    verify(settingService).remove(any(), any(), eq(SUBSCRIPTION_ID));
    when(settingService.getSettingsByContextAndScope(any(), eq(JOHN), any(), any())).thenReturn(Map.of());

    assertFalse(pwaSubscriptionStorage.hasCachedSubscription(JOHN));
    verifyReads(JOHN, 2);
  }

  @SuppressWarnings("rawtypes")
  private void mockSubscriptions(String username) {
    Map<String, SettingValue> settings = Map.of(SUBSCRIPTION_ID,
                                                SettingValue.create(JsonUtils.toJsonString(newSubscription())));
    when(settingService.getSettingsByContextAndScope(any(), eq(username), any(), any())).thenReturn(settings);
  }

  private void verifyReads(String username, int count) {
    verify(settingService, times(count)).getSettingsByContextAndScope(any(), eq(username), any(), any());
  }

  private UserPushSubscription newSubscription() {
    UserPushSubscription subscription = new UserPushSubscription();
    subscription.setId(SUBSCRIPTION_ID);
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
