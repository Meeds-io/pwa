/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2024 Meeds Association contact@meeds.io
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

import static io.meeds.pwa.service.PwaManifestService.DEPRECATED_PUSH_CHANNEL_ID;
import static io.meeds.pwa.service.PwaManifestService.PWA_BACKGROUND_COLOR;
import static io.meeds.pwa.service.PwaManifestService.PWA_DESCRIPTION;
import static io.meeds.pwa.service.PwaManifestService.PWA_FEATURE;
import static io.meeds.pwa.service.PwaManifestService.PWA_LARGE_ICON;
import static io.meeds.pwa.service.PwaManifestService.PWA_LARGE_ICON_BASE_PATH;
import static io.meeds.pwa.service.PwaManifestService.PWA_NAME;
import static io.meeds.pwa.service.PwaManifestService.PWA_SMALL_ICON;
import static io.meeds.pwa.service.PwaManifestService.PWA_SMALL_ICON_BASE_PATH;
import static io.meeds.pwa.service.PwaManifestService.PWA_THEME_COLOR;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.repository.init.ResourceReader;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import org.exoplatform.commons.api.notification.channel.AbstractChannel;
import org.exoplatform.commons.api.notification.channel.ChannelManager;
import org.exoplatform.commons.api.notification.model.ChannelKey;
import org.exoplatform.commons.api.settings.ExoFeatureService;
import org.exoplatform.commons.api.settings.SettingService;
import org.exoplatform.commons.api.settings.SettingValue;
import org.exoplatform.commons.api.settings.data.Context;
import org.exoplatform.commons.api.settings.data.Scope;
import org.exoplatform.commons.file.model.FileInfo;
import org.exoplatform.commons.file.model.FileItem;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.commons.file.services.FileStorageException;
import org.exoplatform.container.configuration.ConfigurationManager;
import org.exoplatform.portal.branding.BrandingService;
import org.exoplatform.portal.branding.model.Branding;
import org.exoplatform.portal.branding.model.Favicon;
import org.exoplatform.portal.branding.model.Logo;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.resources.ResourceBundleService;
import org.exoplatform.services.thumbnail.ImageResizeService;
import org.exoplatform.services.thumbnail.ImageThumbnailService;
import org.exoplatform.upload.UploadResource;
import org.exoplatform.upload.UploadService;

import io.meeds.pwa.model.ManifestIcon;
import io.meeds.pwa.model.PwaManifest;
import io.meeds.pwa.model.PwaManifestUpdate;

@SpringBootTest(classes = {
  PwaManifestService.class,
})
@TestPropertySource(properties = {
  "pwa.manifest.id=manifestId",
  "pwa.manifest.version=V4",
  "pwa.manifest.description=manifestDescriptionKey",
  "pwa.manifest.path=pwaManifestPath",
})
@ExtendWith(MockitoExtension.class)
public class PwaManifestServiceTest {

  private static final String   TEST_ICON_PNG            = "test_icon.png";

  private static final String   THEME_COLOR_OTHER        = "themeColor2";

  private static final String   BACKGROUND_COLOR_OTHER   = "backgroundColor2";

  private static final Random   RANDOM                   = new Random();

  private static final String   TEST_USER                = "testUser";

  private static final String   PRIMARY_COLOR            = "defaultPrimaryColor";

  private static final String   LARGE_ICON_FILE_ID       = "15";

  private static final String   SMALL_ICON_FILE_ID       = "12";

  private static final String   MANIFEST_DESCRIPTION     = "manifestDescription";

  private static final String   THEME_COLOR              = "themeColor";

  private static final String   BACKGROUND_COLOR         = "backgroundColor";

  private static final String   MANIFEST_NAME            = "manifestName";

  private static final String   MANIFEST_ID              = "manifestId";

  private static final String   MANIFEST_VERSION         = "V4";

  private static final String   MANIFEST_DESCRIPTION_KEY = "manifestDescriptionKey";

  private static final String   PWA_MANIFEST_PATH        = "pwaManifestPath";

  @MockitoBean
  private SettingService        settingService;

  @MockitoBean
  private FileService           fileService;

  @MockitoBean
  private UploadService         uploadService;

  @MockitoBean
  private BrandingService       brandingService;

  @MockitoBean
  private ConfigurationManager  configurationManager;

  @MockitoBean
  private ExoFeatureService     featureService;

  @MockitoBean
  private ResourceBundleService resourceBundleService;

  @MockitoBean
  private ImageThumbnailService imageThumbnailService;

  @MockitoBean
  private ImageResizeService    imageResizeService;

  @MockitoBean
  private ChannelManager        channelManager;

  @MockitoBean
  private ListenerService       listenerService;

  @Autowired
  private PwaManifestService    pwaManifestService;

  @Mock
  private AbstractChannel       channel;

  @Mock
  private FileItem              smallIconFileItem;

  @Mock
  private FileInfo              smallIconFileInfo;

  @Mock
  private FileItem              largeIconFileItem;

  @Mock
  private FileInfo              largeIconFileInfo;

  @Mock
  private Branding              branding;

  @Mock
  private Logo                  brandingLogo;

  @Mock
  private Favicon               brandingFavicon;

  @Test
  public void initWithMinimalData() {
    when(channelManager.getChannel(ChannelKey.key(DEPRECATED_PUSH_CHANNEL_ID))).thenReturn(channel);

    pwaManifestService.init();

    assertFalse(pwaManifestService.isPwaEnabled());
    verify(channel).setEnabled(true);

    assertEquals(pwaManifestService.getPwaManifest().getManifestId(), MANIFEST_ID);
    assertEquals(pwaManifestService.getPwaManifest().getVersion(), MANIFEST_VERSION);
    assertEquals(pwaManifestService.getPwaManifest().getDescriptionKey(), MANIFEST_DESCRIPTION_KEY);
    assertEquals(pwaManifestService.getPwaManifestPath(), PWA_MANIFEST_PATH);
    assertNull(pwaManifestService.getPwaManifest().getName());
    assertNull(pwaManifestService.getPwaManifest().getBackgroundColor());
    assertNull(pwaManifestService.getPwaManifest().getThemeColor());
    assertNull(pwaManifestService.getPwaManifest().getDescription());
    assertNull(pwaManifestService.getPwaManifest().getSmallIconPath());
    assertNull(pwaManifestService.getPwaManifest().getLargeIconPath());

    verify(listenerService, atLeast(1)).addListener(eq(BrandingService.BRANDING_UPDATED_EVENT), any());
  }

  @Test
  public void initWithFullData() throws Exception {
    mockWithStoredValues();

    pwaManifestService.init();

    assertTrue(pwaManifestService.isPwaEnabled());
    verify(channel).setEnabled(false);

    assertEquals(pwaManifestService.getPwaManifestPath(), PWA_MANIFEST_PATH);
    PwaManifest pwaManifest = pwaManifestService.getPwaManifest();
    assertNotNull(pwaManifest);
    assertNotNull(pwaManifest.getTemplate());

    assertEquals(MANIFEST_ID, pwaManifest.getManifestId());
    assertEquals(MANIFEST_VERSION, pwaManifest.getVersion());
    assertEquals(MANIFEST_DESCRIPTION_KEY, pwaManifest.getDescriptionKey());
    assertEquals(MANIFEST_NAME, pwaManifest.getName());
    assertEquals(BACKGROUND_COLOR, pwaManifest.getBackgroundColor());
    assertEquals(THEME_COLOR, pwaManifest.getThemeColor());
    assertEquals(MANIFEST_DESCRIPTION, pwaManifest.getDescription());
    assertNotNull(pwaManifest.getSmallIconPath());
    assertNotNull(pwaManifest.getLargeIconPath());
    assertTrue(pwaManifest.getSmallIconPath().contains(PWA_SMALL_ICON_BASE_PATH));
    assertTrue(pwaManifest.getLargeIconPath().contains(PWA_LARGE_ICON_BASE_PATH));

    verify(listenerService, atLeast(1)).addListener(eq(BrandingService.BRANDING_UPDATED_EVENT), any());
  }

  @Test
  public void initWithBrandingData() throws Exception {
    mockWithBrandingValues();
    pwaManifestService.init();

    assertTrue(pwaManifestService.isPwaEnabled());
    verify(channel).setEnabled(false);

    assertEquals(pwaManifestService.getPwaManifestPath(), PWA_MANIFEST_PATH);
    PwaManifest pwaManifest = pwaManifestService.getPwaManifest();
    assertNotNull(pwaManifest);
    assertNotNull(pwaManifest.getTemplate());

    assertEquals(MANIFEST_ID, pwaManifest.getManifestId());
    assertEquals(MANIFEST_VERSION, pwaManifest.getVersion());
    assertEquals(MANIFEST_DESCRIPTION_KEY, pwaManifest.getDescriptionKey());
    assertEquals(MANIFEST_NAME, pwaManifest.getName());
    assertNull(pwaManifest.getBackgroundColor());
    assertNull(pwaManifest.getThemeColor());
    assertEquals(MANIFEST_DESCRIPTION, pwaManifest.getDescription());
    assertNotNull(pwaManifest.getSmallIconPath());
    assertNotNull(pwaManifest.getLargeIconPath());
    assertTrue(pwaManifest.getSmallIconPath().contains(PWA_SMALL_ICON_BASE_PATH));
    assertTrue(pwaManifest.getLargeIconPath().contains(PWA_LARGE_ICON_BASE_PATH));

    assertEquals(PRIMARY_COLOR, pwaManifestService.getThemeColor());

    verify(listenerService, atLeast(1)).addListener(eq(BrandingService.BRANDING_UPDATED_EVENT), any());
  }

  @Test
  public void getManifestHash() throws Exception {
    mockBrandingAttributes();

    long manifestHash = pwaManifestService.getManifestHash();
    assertNotEquals(0l, manifestHash);
    assertEquals(manifestHash, pwaManifestService.getManifestHash()); // No
                                                                      // change

    mockWithStoredValues();
    pwaManifestService.refreshManifest();
    assertNotEquals(manifestHash, pwaManifestService.getManifestHash());
  }

  @Test
  public void iconPathsCarryTheIdOfTheFileTheIconComesFrom() throws Exception {
    mockWithStoredValues();
    pwaManifestService.init();

    assertEquals(PWA_LARGE_ICON_BASE_PATH + "/" + LARGE_ICON_FILE_ID, pwaManifestService.getLargeIconPath());
    assertEquals(PWA_SMALL_ICON_BASE_PATH + "/" + SMALL_ICON_FILE_ID, pwaManifestService.getSmallIconPath());
  }

  @Test
  public void smallIconIsReadAgainWhenTheBrandingFileChanged() throws Exception {
    mockWithBrandingValues();
    when(brandingService.getFaviconId()).thenReturn(Long.parseLong(SMALL_ICON_FILE_ID));
    pwaManifestService.init();
    assertEquals(Long.parseLong(SMALL_ICON_FILE_ID), pwaManifestService.getSmallIcon().getFileId());

    // published on another node: this one is not told by an event
    when(brandingService.getFaviconId()).thenReturn(99L);
    when(brandingFavicon.getFileId()).thenReturn(99L);

    assertEquals(99L, pwaManifestService.getSmallIcon().getFileId());
    assertEquals(PWA_SMALL_ICON_BASE_PATH + "/99", pwaManifestService.getSmallIconPath());
  }

  @Test
  public void monochromeIconLeavesTheSmallIconAsItIs() throws Exception {
    mockWithStoredValues();
    byte[] png;
    try (InputStream stream = getClass().getClassLoader().getResourceAsStream("test_icon.png")) {
      png = stream.readAllBytes();
    }
    when(smallIconFileItem.getAsByte()).thenAnswer(invocation -> png.clone());
    pwaManifestService.init();

    ManifestIcon monochromeIcon = pwaManifestService.getMonochromeIcon();

    assertNotNull(monochromeIcon);
    assertArrayEquals(png, pwaManifestService.getSmallIcon().getData());
    assertFalse(Arrays.equals(png, monochromeIcon.getData()));
  }

  @Test
  public void manifestIsBuiltAgainWhenTheBrandingStampMoved() throws Exception {
    mockWithBrandingValues();
    mockBrandingAttributes();
    when(branding.getThemeStyle()).thenReturn(Collections.singletonMap("primaryColor", PRIMARY_COLOR));
    when(brandingService.getLastUpdatedTime()).thenReturn(1L);
    pwaManifestService.init();
    assertTrue(pwaManifestService.getManifestContent().contains("\"" + MANIFEST_NAME + "\""));

    // renamed from another node: the stamp is what this node sees
    mockSettingValue(PWA_NAME, "renamed");
    assertTrue(pwaManifestService.getManifestContent().contains("\"" + MANIFEST_NAME + "\""));
    when(brandingService.getLastUpdatedTime()).thenReturn(2L);

    assertTrue(pwaManifestService.getManifestContent().contains("\"renamed\""));
  }

  @Test
  public void getSmallIcon() throws Exception {
    mockWithStoredValues();
    pwaManifestService.init();

    ManifestIcon smallIcon = pwaManifestService.getSmallIcon();
    assertNotNull(smallIcon);
    assertEquals(smallIconFileItem.getAsByte().length, smallIcon.getData().length);
  }

  @Test
  public void getMonochromeIcon() throws Exception {

    mockSettingsService();
    mockFeatureService();
    mockManifestFileContent();
    mockBrandingAttributes();
    mockIconFiles();

    pwaManifestService.init();

    PwaManifestUpdate manifestUpdate = new PwaManifestUpdate();
    manifestUpdate.setEnabled(true);
    manifestUpdate.setName("Name2");
    manifestUpdate.setDescription("Description2");
    manifestUpdate.setLargeIconUploadId("largeIconUploadId");
    manifestUpdate.setSmallIconUploadId("smallIconUploadId");

    manifestUpdate.setThemeColor(THEME_COLOR_OTHER);
    manifestUpdate.setBackgroundColor("eval");

    assertThrows(IllegalArgumentException.class, () -> pwaManifestService.updateManifest(manifestUpdate, TEST_USER));

    manifestUpdate.setThemeColor("eval");
    manifestUpdate.setBackgroundColor(BACKGROUND_COLOR_OTHER);
    assertThrows(IllegalArgumentException.class, () -> pwaManifestService.updateManifest(manifestUpdate, TEST_USER));

    manifestUpdate.setThemeColor(THEME_COLOR_OTHER);
    manifestUpdate.setBackgroundColor(BACKGROUND_COLOR_OTHER);
    assertThrows(IllegalArgumentException.class, () -> pwaManifestService.updateManifest(manifestUpdate, TEST_USER));

    when(fileService.writeFile(any())).thenAnswer(invocation -> {
      FileItem fileItem = invocation.getArgument(0);
      FileInfo fileInfo = mock(FileInfo.class);
      fileItem.setFileInfo(fileInfo);
      when(fileInfo.getId()).thenReturn(RANDOM.nextLong());
      return fileItem;
    });

    UploadResource largeIconUploadResource = mock(UploadResource.class);
    when(uploadService.getUploadResource(manifestUpdate.getLargeIconUploadId())).thenReturn(largeIconUploadResource);
    when(largeIconUploadResource.getStoreLocation()).thenReturn(getClass().getClassLoader()
                                                                          .getResource(TEST_ICON_PNG)
                                                                          .getPath());
    UploadResource smallIconUploadResource = mock(UploadResource.class);
    when(uploadService.getUploadResource(manifestUpdate.getSmallIconUploadId())).thenReturn(smallIconUploadResource);
    when(smallIconUploadResource.getStoreLocation()).thenReturn(getClass().getClassLoader()
                                                                          .getResource(TEST_ICON_PNG)
                                                                          .getPath());

    InputStream is = ResourceReader.class.getClassLoader()
                                         .getResourceAsStream(TEST_ICON_PNG);

    ByteArrayOutputStream baos = new ByteArrayOutputStream();

    if (is == null) {
      throw new IllegalArgumentException("Ressource unavailable");
    }

    byte[] buffer = new byte[4096];
    int bytesRead;

    while ((bytesRead = is.read(buffer)) != -1) {
      baos.write(buffer, 0, bytesRead);
    }

    byte[] data = baos.toByteArray();

    FileInfo fileInfo = mock(FileInfo.class);
    when(fileInfo.getUpdatedDate()).thenReturn(new Date(System.currentTimeMillis()));
    when(fileInfo.getSize()).thenReturn(Long.valueOf(data.length));
    FileItem monoChromeIconFileItem = new FileItem(fileInfo, new ByteArrayInputStream(data));
    when(fileService.getFile(anyLong())).thenReturn(monoChromeIconFileItem);

    pwaManifestService.updateManifest(manifestUpdate, TEST_USER);

    pwaManifestService.init();

    ManifestIcon monochromeIcon = pwaManifestService.getMonochromeIcon();
    assertNotNull(monochromeIcon);
  }

  @Test
  public void getSmallIconWithNoDimensions() throws Exception {
    mockWithStoredValues();
    pwaManifestService.init();

    ManifestIcon smallIcon = pwaManifestService.getSmallIcon(null);
    assertNotNull(smallIcon);
    assertEquals(smallIconFileItem.getAsByte().length, smallIcon.getData().length);

    smallIcon = pwaManifestService.getSmallIcon(" ");
    assertNotNull(smallIcon);
    assertEquals(smallIconFileItem.getAsByte().length, smallIcon.getData().length);
  }

  @Test
  public void getLargeIcon() throws Exception {
    mockWithStoredValues();
    pwaManifestService.init();

    ManifestIcon largeIcon = pwaManifestService.getLargeIcon();
    assertNotNull(largeIcon);
    assertEquals(largeIconFileItem.getAsByte().length, largeIcon.getData().length);
  }

  @Test
  public void getLargeIconWithNoDimensions() throws Exception {
    mockWithStoredValues();
    pwaManifestService.init();

    ManifestIcon largeIcon = pwaManifestService.getLargeIcon(null);
    assertNotNull(largeIcon);
    assertEquals(largeIconFileItem.getAsByte().length, largeIcon.getData().length);

    largeIcon = pwaManifestService.getLargeIcon(" ");
    assertNotNull(largeIcon);
    assertEquals(largeIconFileItem.getAsByte().length, largeIcon.getData().length);
  }

  @Test
  public void getLargeIconWithDimensions() throws Exception {
    mockWithStoredValues();
    pwaManifestService.init();

    FileItem thumbnailFileItem = mock(FileItem.class);
    FileInfo thumbnailFileInfo = mock(FileInfo.class);
    when(thumbnailFileItem.getFileInfo()).thenReturn(thumbnailFileInfo);
    when(imageThumbnailService.getOrCreateThumbnail(any(),
                                                    eq(largeIconFileItem),
                                                    eq(144),
                                                    eq(144))).thenReturn(thumbnailFileItem);
    when(thumbnailFileItem.getAsStream()).thenAnswer(invocation -> new ByteArrayInputStream(new byte[] { 1, 2, 3 }));
    when(thumbnailFileInfo.getId()).thenReturn(5l);
    ManifestIcon largeIcon = pwaManifestService.getLargeIcon("100x100");
    assertNotNull(largeIcon);
    assertEquals(3, largeIcon.getData().length);
    assertEquals(5l, largeIcon.getFileId());
  }

  // the service keeps the icons it read, so a later case leaves some stubs unused
  @MockitoSettings(strictness = Strictness.LENIENT)
  @ParameterizedTest
  @CsvSource({
      "1x1,72", "72x72,72", "73x73,144", "100x50,144", "144x144,144", "50x145,192", "192x192,192", "193x1,512",
      "512x512,512", "513x513,1024", "1024x1024,1024", "1025x1025,1024", "2000x3,1024", "99999999999999999999x1,1024",
  })
  public void iconsAreServedAsSquaresOfAListedSide(String asked, int served) throws Exception {
    mockWithStoredValues();
    FileItem thumbnailFileItem = mock(FileItem.class);
    FileInfo thumbnailFileInfo = mock(FileInfo.class);
    when(thumbnailFileItem.getFileInfo()).thenReturn(thumbnailFileInfo);
    when(thumbnailFileItem.getAsStream()).thenAnswer(invocation -> new ByteArrayInputStream(new byte[] { 1 }));
    when(imageThumbnailService.getOrCreateThumbnail(any(), any(), anyInt(), anyInt())).thenReturn(thumbnailFileItem);

    pwaManifestService.getLargeIcon(asked);
    pwaManifestService.getSmallIcon(asked);

    verify(imageThumbnailService).getOrCreateThumbnail(any(), eq(largeIconFileItem), eq(served), eq(served));
    verify(imageThumbnailService).getOrCreateThumbnail(any(), eq(smallIconFileItem), eq(served), eq(served));
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "test", "72", "x", "72x", "x72", "72x72x72", "72X72", " 72x72", "-72x72", "0x72", "72x0", "0x0",
  })
  public void aSizeThatCannotBeReadIsRefusedBeforeAnyFileIsRead(String asked) throws Exception {
    // icons this node hasn't read yet: reading them would show
    mockSettingValue(PWA_LARGE_ICON, "4242");
    mockSettingValue(PWA_SMALL_ICON, "4343");

    assertThrows(InvalidIconSizeException.class, () -> pwaManifestService.getLargeIcon(asked));
    assertThrows(InvalidIconSizeException.class, () -> pwaManifestService.getSmallIcon(asked));

    verify(fileService, never()).getFile(anyLong());
    verify(imageThumbnailService, never()).getOrCreateThumbnail(any(), any(), anyInt(), anyInt());
  }

  // the service keeps the icons it read, so a run after others leaves some stubs unused
  @MockitoSettings(strictness = Strictness.LENIENT)
  @Test
  public void aSizeAskedForAMissingIconFileGivesNoIcon() throws Exception {
    mockWithStoredValues();
    assertNotNull(pwaManifestService.getLargeIcon());
    // the large icon is read, then its file is gone
    when(fileService.getFile(Long.parseLong(LARGE_ICON_FILE_ID))).thenReturn(null);
    // the small icon's file can't be read at all
    mockSettingValue(PWA_SMALL_ICON, "4343");
    when(fileService.getFile(4343L)).thenReturn(null);

    assertNull(pwaManifestService.getLargeIcon("144x144"));
    assertNull(pwaManifestService.getSmallIcon("72x72"));
    // the large icon's file is recorded, its content is gone
    when(fileService.getFile(Long.parseLong(LARGE_ICON_FILE_ID))).thenReturn(largeIconFileItem);
    when(largeIconFileItem.getAsByte()).thenReturn(null);
    assertNull(pwaManifestService.getLargeIcon("144x144"));
    verify(imageThumbnailService, never()).getOrCreateThumbnail(any(), any(), anyInt(), anyInt());
  }

  @Test
  public void updateManifest() throws Exception {
    mockSettingsService();
    mockFeatureService();
    mockManifestFileContent();
    mockBrandingAttributes();
    mockIconFiles();

    pwaManifestService.init();

    PwaManifestUpdate manifestUpdate = new PwaManifestUpdate();
    manifestUpdate.setEnabled(true);
    manifestUpdate.setName("Name2");
    manifestUpdate.setDescription("Description2");
    manifestUpdate.setLargeIconUploadId("largeIconUploadId");
    manifestUpdate.setSmallIconUploadId("smallIconUploadId");

    manifestUpdate.setThemeColor(THEME_COLOR_OTHER);
    manifestUpdate.setBackgroundColor("eval");

    assertThrows(IllegalArgumentException.class, () -> pwaManifestService.updateManifest(manifestUpdate, TEST_USER));

    manifestUpdate.setThemeColor("eval");
    manifestUpdate.setBackgroundColor(BACKGROUND_COLOR_OTHER);
    assertThrows(IllegalArgumentException.class, () -> pwaManifestService.updateManifest(manifestUpdate, TEST_USER));

    manifestUpdate.setThemeColor(THEME_COLOR_OTHER);
    manifestUpdate.setBackgroundColor(BACKGROUND_COLOR_OTHER);
    assertThrows(IllegalArgumentException.class, () -> pwaManifestService.updateManifest(manifestUpdate, TEST_USER));

    when(fileService.writeFile(any())).thenAnswer(invocation -> {
      FileItem fileItem = invocation.getArgument(0);
      FileInfo fileInfo = mock(FileInfo.class);
      fileItem.setFileInfo(fileInfo);
      when(fileInfo.getId()).thenReturn(RANDOM.nextLong());
      return fileItem;
    });

    UploadResource largeIconUploadResource = mock(UploadResource.class);
    when(uploadService.getUploadResource(manifestUpdate.getLargeIconUploadId())).thenReturn(largeIconUploadResource);
    when(largeIconUploadResource.getStoreLocation()).thenReturn(getClass().getClassLoader()
                                                                          .getResource(TEST_ICON_PNG)
                                                                          .getPath());
    UploadResource smallIconUploadResource = mock(UploadResource.class);
    when(uploadService.getUploadResource(manifestUpdate.getSmallIconUploadId())).thenReturn(smallIconUploadResource);
    when(smallIconUploadResource.getStoreLocation()).thenReturn(getClass().getClassLoader()
                                                                          .getResource(TEST_ICON_PNG)
                                                                          .getPath());
    pwaManifestService.updateManifest(manifestUpdate, TEST_USER);
    assertTrue(pwaManifestService.isPwaEnabled());
    PwaManifest pwaManifest = pwaManifestService.getPwaManifest();
    assertNotNull(pwaManifest);
    assertEquals(manifestUpdate.getName(), pwaManifest.getName());
    assertEquals(manifestUpdate.getDescription(), pwaManifest.getDescription());
    assertEquals(manifestUpdate.getThemeColor(), pwaManifest.getThemeColor());
    assertEquals(manifestUpdate.getBackgroundColor(), pwaManifest.getBackgroundColor());
    assertNotEquals(Long.parseLong(LARGE_ICON_FILE_ID), pwaManifestService.getLargeIcon().getFileId());
    assertNotEquals(Long.parseLong(SMALL_ICON_FILE_ID), pwaManifestService.getSmallIcon().getFileId());
  }

  private void mockWithStoredValues() throws Exception {
    when(channelManager.getChannel(ChannelKey.key(DEPRECATED_PUSH_CHANNEL_ID))).thenReturn(channel);
    when(featureService.isActiveFeature(PWA_FEATURE)).thenReturn(true);
    mockManifestFileContent();
    mockSettingValue(PWA_NAME, MANIFEST_NAME);
    mockSettingValue(PWA_DESCRIPTION, MANIFEST_DESCRIPTION);
    mockSettingValue(PWA_BACKGROUND_COLOR, BACKGROUND_COLOR);
    mockSettingValue(PWA_THEME_COLOR, THEME_COLOR);

    mockIconFiles();
  }

  private void mockWithBrandingValues() throws Exception {
    when(channelManager.getChannel(ChannelKey.key(DEPRECATED_PUSH_CHANNEL_ID))).thenReturn(channel);
    when(featureService.isActiveFeature(PWA_FEATURE)).thenReturn(true);
    when(brandingService.getDefaultLanguage()).thenReturn(Locale.ENGLISH.toLanguageTag());
    when(resourceBundleService.getSharedString(MANIFEST_DESCRIPTION_KEY, Locale.ENGLISH)).thenReturn(MANIFEST_DESCRIPTION);
    when(brandingService.getThemeStyle()).thenReturn(Collections.singletonMap("primaryColor", PRIMARY_COLOR));

    mockManifestFileContent();
    mockSettingValue(PWA_NAME, MANIFEST_NAME);

    mockBrandingIconFiles();
  }

  @SuppressWarnings("resource")
  private void mockManifestFileContent() throws Exception {
    when(configurationManager.getInputStream(PWA_MANIFEST_PATH)).thenAnswer(invocation -> getClass().getClassLoader()
                                                                                                    .getResourceAsStream("pwa/manifest.json"));
  }

  private void mockBrandingAttributes() {
    when(brandingService.getBrandingInformation(false)).thenReturn(branding);
    when(branding.getDefaultLanguage()).thenReturn(Locale.ENGLISH.toLanguageTag());
    when(branding.getDirection()).thenReturn("ltr");
  }

  private void mockBrandingIconFiles() {
    mockBrandingLogoFile();
    mockBrandingFaviconFile();
  }

  private void mockBrandingLogoFile() {
    when(brandingService.getFavicon()).thenReturn(brandingFavicon);
    when(brandingFavicon.getData()).thenAnswer(invocation -> new byte[] { 1, 2 });
    when(brandingFavicon.getFileId()).thenReturn(Long.parseLong(SMALL_ICON_FILE_ID));
    when(brandingFavicon.getSize()).thenReturn(2l);
    when(brandingFavicon.getUpdatedDate()).thenReturn(System.currentTimeMillis());
  }

  private void mockBrandingFaviconFile() {
    when(brandingService.getLogo()).thenReturn(brandingLogo);
    when(brandingLogo.getData()).thenAnswer(invocation -> new byte[] { 1 });
    when(brandingLogo.getFileId()).thenReturn(Long.parseLong(LARGE_ICON_FILE_ID));
    when(brandingLogo.getSize()).thenReturn(1l);
    when(brandingLogo.getUpdatedDate()).thenReturn(System.currentTimeMillis());
  }

  private void mockIconFiles() throws FileStorageException {
    mockLargeIconFile();
    mockSmallIconFile();
    mockSettingValue(PWA_SMALL_ICON, SMALL_ICON_FILE_ID);
    mockSettingValue(PWA_LARGE_ICON, LARGE_ICON_FILE_ID);
  }

  private void mockSmallIconFile() throws FileStorageException {
    when(fileService.getFile(Long.parseLong(SMALL_ICON_FILE_ID))).thenReturn(smallIconFileItem);
    when(smallIconFileItem.getAsByte()).thenAnswer(invocation -> new byte[] { 1, 2 });
    when(smallIconFileItem.getFileInfo()).thenReturn(smallIconFileInfo);
    when(smallIconFileInfo.getSize()).thenReturn(2l);
    when(smallIconFileInfo.getUpdatedDate()).thenReturn(new Date());
  }

  private void mockLargeIconFile() throws FileStorageException {
    when(fileService.getFile(Long.parseLong(LARGE_ICON_FILE_ID))).thenReturn(largeIconFileItem);
    when(largeIconFileItem.getAsByte()).thenAnswer(invocation -> new byte[] { 1 });
    when(largeIconFileItem.getFileInfo()).thenReturn(largeIconFileInfo);
    when(largeIconFileInfo.getSize()).thenReturn(1l);
    when(largeIconFileInfo.getUpdatedDate()).thenReturn(new Date());
  }

  @SuppressWarnings({ "unchecked", "rawtypes" })
  private void mockSettingValue(String key, String value) {
    when(settingService.get(Context.GLOBAL,
                            Scope.GLOBAL,
                            key)).thenReturn((SettingValue) SettingValue.create(value));
  }

  @SuppressWarnings({ "rawtypes", "unchecked" })
  private void mockSettingsService() {
    doAnswer(invocation -> {
      Context context = invocation.getArgument(0);
      Scope scope = invocation.getArgument(1);
      String key = invocation.getArgument(2);
      SettingValue value = invocation.getArgument(3);
      when(settingService.get(context, scope, key)).thenReturn(value);
      return null;
    }).when(settingService)
      .set(any(),
           any(),
           any(),
           any());
  }

  private void mockFeatureService() {
    doAnswer(invocation -> {
      String featureName = invocation.getArgument(0);
      boolean enabled = invocation.getArgument(1);
      when(featureService.isActiveFeature(featureName)).thenReturn(enabled);
      return null;
    }).when(featureService).saveActiveFeature(any(), anyBoolean());
  }

}
