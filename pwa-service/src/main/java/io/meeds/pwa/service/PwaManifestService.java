/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2024 Meeds Association contact@meeds.io
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * 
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

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import org.exoplatform.commons.api.notification.channel.AbstractChannel;
import org.exoplatform.commons.api.notification.channel.ChannelManager;
import org.exoplatform.commons.api.notification.model.ChannelKey;
import org.exoplatform.commons.api.settings.ExoFeatureService;
import org.exoplatform.commons.api.settings.SettingService;
import org.exoplatform.commons.api.settings.SettingValue;
import org.exoplatform.commons.api.settings.data.Context;
import org.exoplatform.commons.api.settings.data.Scope;
import org.exoplatform.commons.file.model.FileItem;
import org.exoplatform.commons.file.services.FileService;
import org.exoplatform.commons.file.services.FileStorageException;
import org.exoplatform.commons.utils.IOUtil;
import org.exoplatform.commons.utils.PropertyManager;
import org.exoplatform.container.configuration.ConfigurationManager;
import org.exoplatform.portal.branding.BrandingService;
import org.exoplatform.portal.branding.model.BrandingFile;
import org.exoplatform.portal.branding.model.Favicon;
import org.exoplatform.portal.branding.model.Logo;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.services.resources.ResourceBundleService;
import org.exoplatform.services.thumbnail.ImageResizeService;
import org.exoplatform.services.thumbnail.ImageThumbnailService;
import org.exoplatform.upload.UploadResource;
import org.exoplatform.upload.UploadService;

import io.meeds.common.ContainerTransactional;
import io.meeds.pwa.model.ManifestIcon;
import io.meeds.pwa.model.PwaManifest;
import io.meeds.pwa.model.PwaManifestUpdate;
import io.meeds.pwa.model.PwaShortcut;
import io.meeds.pwa.plugin.PwaShortcutPlugin;
import io.meeds.social.util.JsonUtils;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.SneakyThrows;

@Service
public class PwaManifestService {

  private static final Log        LOG                        = ExoLogger.getExoLogger(PwaManifestService.class);

  public static final String      RESET_ATTACHMENT_ID        = "0";

  public static final String      DEPRECATED_PUSH_CHANNEL_ID = "PUSH_CHANNEL";

  public static final String      PWA_LARGE_ICON_BASE_PATH   = "/pwa/rest/manifest/largeIcon";                  // NOSONAR

  public static final String      PWA_SMALL_ICON_BASE_PATH   = "/pwa/rest/manifest/smallIcon";                  // NOSONAR

  public static final String      FILE_API_NAME_SPACE        = "CompanyBranding";

  public static final String      PWA_LARGE_ICON_NAME        = "largeIcon.png";

  public static final String      PWA_SMALL_ICON_NAME        = "smallIcon.png";

  public static final String      PWA_FEATURE                = "pwa";

  public static final String      PWA_NAME                   = "pwa.name";

  public static final String      PWA_DESCRIPTION            = "pwa.description";

  public static final String      PWA_BACKGROUND_COLOR       = "pwa.backgroundColor";

  public static final String      PWA_THEME_COLOR            = "pwa.themeColor";

  public static final String      PWA_LARGE_ICON             = "pwa.illustration512";

  public static final String      PWA_SMALL_ICON             = "pwa.illustration71";

  public static final boolean     DEVELOPPING                = PropertyManager.isDevelopping();

  public static final String      DEFAULT_DOMAIN_NAME        = "localhost";

  public static final String      SHORTCUTS_NAME             = "$shortcuts";

  public static final String      DOMAIN_URL_PARAM_NAME      = "gatein.email.domain.url";

  public static final String      INVALID_ICON_SIZE_MESSAGE  = "pwaManifest.iconSizeNotValid";

  /**
   * The sides of the square icons served, smallest first: those the manifest,
   * the service worker and the shortcuts ask for
   */
  private static final int[]      ICON_SIZES                 = { 72, 144, 192, 512, 1024 };

  private static final Pattern    ICON_SIZE_PATTERN          = Pattern.compile("(\\d+)x(\\d+)");

  @Autowired
  private SettingService          settingService;

  @Autowired
  private FileService             fileService;

  @Autowired
  private UploadService           uploadService;

  @Autowired
  private BrandingService         brandingService;

  @Autowired
  private ConfigurationManager    configurationManager;

  @Autowired
  private ExoFeatureService       featureService;

  @Autowired
  private ResourceBundleService   resourceBundleService;

  @Autowired
  private ImageThumbnailService   imageThumbnailService;

  @Autowired
  private ImageResizeService      imageResizeService;

  @Autowired
  private ChannelManager          channelManager;

  @Autowired
  private ListenerService         listenerService;

  @Value("${pwa.manifest.id:}")
  private String                  manifestId;

  @Value("${pwa.manifest.version:}")
  private String                  manifestVersion;

  @Value("${pwa.manifest.description:}")
  private String                  manifestDescriptionKey;

  @Getter
  @Value("${pwa.manifest.path:jar:/pwa/manifest.json}")
  private String                  pwaManifestPath;

  @Autowired(required = false)
  private List<PwaShortcutPlugin> shortcutPlugins;

  @Getter
  private PwaManifest             pwaManifest                = new PwaManifest();

  private ManifestIcon            largeIcon                  = null;

  private ManifestIcon            smallIcon                  = null;

  private ManifestIcon            monochromeIcon             = null;

  private long                    manifestStamp              = -1;

  @PostConstruct
  @ContainerTransactional
  public void init() {
    try {
      computePwaProperties();
    } catch (Exception e) {
      LOG.error("Error while initializing PWA properties", e);
    }
    listenerService.addListener(BrandingService.BRANDING_UPDATED_EVENT, event -> this.computePwaProperties());
  }

  public boolean isPwaEnabled() {
    return pwaManifest.isEnabled();
  }

  public long getManifestHash() {
    return getManifestHash(null);
  }

  public long getManifestHash(String username) {
    return Objects.hash(brandingService.getLastUpdatedTime(), Objects.hash(getManifestContent(username)));
  }

  public String getManifestContent() {
    return getManifestContent(null);
  }

  public String getManifestContent(String username) {
    String content;
    long stamp = brandingService.getLastUpdatedTime();
    if (pwaManifest.getContent() == null || stamp != manifestStamp) {
      // the manifest is built again when the branding stamp moves, whichever node published it
      pwaManifest.setContent(null);
      manifestStamp = stamp;
      computePwaProperties();
      content = pwaManifest.getContent(brandingService.getBrandingInformation(false));
    } else {
      content = pwaManifest.getContent();
    }
    if (content == null) {
      return null;
    } else if (StringUtils.isNotBlank(username) && CollectionUtils.isNotEmpty(shortcutPlugins)) {
      List<PwaShortcut> shortcuts = shortcutPlugins.stream()
                                                   .map(p -> p.getShortcuts(username))
                                                   .flatMap(List::stream)
                                                   .toList();
      return content.replace(SHORTCUTS_NAME, JsonUtils.toJsonString(shortcuts));
    } else {
      return content.replace(SHORTCUTS_NAME, "[]");
    }
  }

  public String getThemeColor() {
    return pwaManifest.isEnabled() && pwaManifest.getThemeColor() != null ? pwaManifest.getThemeColor() :
                                                                          brandingService.getThemeStyle().get("primaryColor");
  }

  public void updateManifest(PwaManifestUpdate manifest, String username) {
    validateCSSInputs(manifest);
    try {
      featureService.saveActiveFeature(PWA_FEATURE, manifest.isEnabled());
      updatePropertyValue(PWA_NAME, manifest.getName(), false);
      updatePropertyValue(PWA_DESCRIPTION, manifest.getDescription(), false);
      updatePropertyValue(PWA_BACKGROUND_COLOR, manifest.getBackgroundColor(), false);
      updatePropertyValue(PWA_THEME_COLOR, manifest.getThemeColor(), false);
      updateBrandingFile(manifest.getLargeIconUploadId(),
                         PWA_LARGE_ICON_NAME,
                         getLargeIcon().getFileId(),
                         PWA_LARGE_ICON,
                         username);
      updateBrandingFile(manifest.getSmallIconUploadId(),
                         PWA_SMALL_ICON_NAME,
                         getSmallIcon().getFileId(),
                         PWA_SMALL_ICON,
                         username);
    } finally {
      this.pwaManifest.setContent(null);
      this.largeIcon = null;
      this.smallIcon = null;
      this.monochromeIcon = null;
      this.getManifestContent(username);
    }
  }

  public ManifestIcon getLargeIcon() {
    // read again as soon as the file it comes from is no more the current one: a node never serves the icon a
    // publication made on another node replaced
    ManifestIcon icon = this.largeIcon;
    Long imageId = getPropertyValueLong(PWA_LARGE_ICON);
    if (icon == null || !isFromFile(icon, imageId, brandingService.getLogoId())) {
      icon = null;
      try {
        if (imageId != null) {
          icon = retrieveStoredBrandingFile(imageId, new ManifestIcon());
        } else {
          Logo brandingLogo = brandingService.getLogo();
          if (brandingLogo != null) {
            icon = new ManifestIcon(null,
                                    brandingLogo.getSize(),
                                    brandingLogo.getData(),
                                    brandingLogo.getUpdatedDate(),
                                    brandingLogo.getFileId());
          }
        }
      } catch (Exception e) {
        LOG.warn("Error retrieving manifest large icon", e);
      }
      this.largeIcon = icon;
      this.monochromeIcon = null;
    }
    return icon;
  }

  /**
   * @param dimensions the size asked, as {@code <width>x<height>}, or blank for
   *          the icon as it is stored
   * @return the large icon, as a square of the served size: the smallest one
   *         that isn't smaller than the larger side asked, else the largest; an
   *         image ImageIO can't read (SVG, ICO, WebP) is served as it is
   *         stored; null when a size is asked and the icon, its file or the
   *         file's content is missing
   * @throws InvalidIconSizeException when the text isn't a size, or a side isn't
   *           above 0
   */
  @SneakyThrows
  public ManifestIcon getLargeIcon(String dimensions) {
    int side = getServedIconSide(dimensions);
    return getBrandingFileThumbnail(getLargeIcon(), side);
  }

  public ManifestIcon getSmallIcon() {
    ManifestIcon icon = this.smallIcon;
    Long imageId = getPropertyValueLong(PWA_SMALL_ICON);
    if (icon == null || !isFromFile(icon, imageId, brandingService.getFaviconId())) {
      icon = null;
      try {
        if (imageId != null) {
          icon = retrieveStoredBrandingFile(imageId, new ManifestIcon());
        } else {
          Favicon brandingFavicon = brandingService.getFavicon();
          if (brandingFavicon != null) {
            icon = new ManifestIcon(null,
                                    brandingFavicon.getSize(),
                                    brandingFavicon.getData(),
                                    brandingFavicon.getUpdatedDate(),
                                    brandingFavicon.getFileId());
          }
        }
      } catch (Exception e) {
        LOG.warn("Error retrieving manifest small icon", e);
      }
      this.smallIcon = icon;
      this.monochromeIcon = null;
    }
    return icon;
  }

  /**
   * @param dimensions the size asked, as {@code <width>x<height>}, or blank for
   *          the icon as it is stored
   * @return the small icon, as a square of the served size: the smallest one
   *         that isn't smaller than the larger side asked, else the largest; an
   *         image ImageIO can't read (SVG, ICO, WebP) is served as it is
   *         stored; null when a size is asked and the icon, its file or the
   *         file's content is missing
   * @throws InvalidIconSizeException when the text isn't a size, or a side isn't
   *           above 0
   */
  @SneakyThrows
  public ManifestIcon getSmallIcon(String dimensions) {
    int side = getServedIconSide(dimensions);
    return getBrandingFileThumbnail(getSmallIcon(), side);
  }

  public String getLargeIconPath() {
    ManifestIcon manifestIcon = getLargeIcon();
    return manifestIcon == null ? null : PWA_LARGE_ICON_BASE_PATH + "/" + manifestIcon.getFileId();
  }

  public String getSmallIconPath() {
    ManifestIcon manifestIcon = getSmallIcon();
    return manifestIcon == null ? null : PWA_SMALL_ICON_BASE_PATH + "/" + manifestIcon.getFileId();
  }

  /**
   * @param icon the icon a node holds
   * @param storedId the file the administrator stored for it, null when none
   * @param brandingId the file of the branding image it falls back to
   * @return true when the icon still comes from the file it must come from
   */
  private boolean isFromFile(ManifestIcon icon, Long storedId, Long brandingId) {
    Long currentId = storedId == null ? brandingId : storedId;
    return currentId != null && currentId == icon.getFileId();
  }

  public void refreshManifest() {
    pwaManifest.setContent(null);
  }

  private void updateBrandingFile(String uploadId, String fileName, Long fileId, String settingKey, String username) {
    try {
      if (StringUtils.equals(RESET_ATTACHMENT_ID, uploadId)
          && (brandingService.getLogoId() == null
              || fileId != brandingService.getLogoId().longValue())
          && (brandingService.getFaviconId() == null
              || fileId != brandingService.getFaviconId().longValue())) {
        removeBrandingFile(fileId, settingKey);
      } else if (!StringUtils.equals(RESET_ATTACHMENT_ID, uploadId)
                 && StringUtils.isNotBlank(uploadId)) {
        updateBrandingFileByUploadId(uploadId, fileName, settingKey, username);
      }
    } catch (RuntimeException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException("Error while updating manifest icon", e);
    }
  }

  private void removeBrandingFile(Long fileId, String settingKey) {
    if (fileId != null && fileId > 0) {
      fileService.deleteFile(fileId);
      settingService.remove(Context.GLOBAL,
                            Scope.GLOBAL,
                            settingKey);
    }
  }

  private void updateBrandingFileByUploadId(String uploadId,
                                            String fileName,
                                            String settingKey,
                                            String username) throws Exception {
    InputStream inputStream = getUploadDataAsStream(uploadId);
    if (inputStream == null) {
      throw new IllegalArgumentException("Cannot update " + fileName +
          ", the object must contain the image data or an upload id");
    } else {
      try (inputStream) {
        int size = inputStream.available();
        FileItem fileItem = new FileItem(0l,
                                         fileName,
                                         "image/png",
                                         FILE_API_NAME_SPACE,
                                         size,
                                         new Date(),
                                         username,
                                         false,
                                         inputStream);
        fileItem = fileService.writeFile(fileItem);
        settingService.set(Context.GLOBAL,
                           Scope.GLOBAL,
                           settingKey,
                           SettingValue.create(String.valueOf(fileItem.getFileInfo().getId())));
      }
    }
  }

  @SneakyThrows
  private void computePwaProperties() {
    pwaManifest.setEnabled(featureService.isActiveFeature(PWA_FEATURE));
    updateNativeAppPushChannelStatus();

    String domainName = getDomainName();
    pwaManifest.setManifestId(domainName);
    pwaManifest.setDomainName(domainName);
    pwaManifest.setFullDomainUrl(getFullDomainUrl());
    if (pwaManifestPath != null && (pwaManifest.getTemplate() == null || DEVELOPPING)) {
      try (InputStream inputStream = configurationManager.getInputStream(pwaManifestPath)) {
        if (inputStream != null) {
          pwaManifest.setTemplate(IOUtil.getStreamContentAsString(inputStream));
        }
      }
    }
    pwaManifest.setName(getPropertyValue(PWA_NAME));
    pwaManifest.setManifestId(manifestId);
    pwaManifest.setVersion(manifestVersion);
    pwaManifest.setBackgroundColor(getPropertyValue(PWA_BACKGROUND_COLOR));
    pwaManifest.setThemeColor(getPropertyValue(PWA_THEME_COLOR));

    computePwaDescription();

    largeIcon = null;
    pwaManifest.setLargeIconPath(getLargeIconPath());

    smallIcon = null;
    pwaManifest.setSmallIconPath(getSmallIconPath());
  }

  private void computePwaDescription() {
    pwaManifest.setDescriptionKey(manifestDescriptionKey);
    pwaManifest.setDescription(getPropertyValue(PWA_DESCRIPTION));
    if (pwaManifest.getDescription() == null
        && pwaManifest.getDescriptionKey() != null
        && brandingService.getDefaultLanguage() != null) {
      pwaManifest.setDescription(resourceBundleService.getSharedString(pwaManifest.getDescriptionKey(),
                                                                       Locale.forLanguageTag(brandingService.getDefaultLanguage())));
    }
  }

  private String getDomainName() {
    String domain = System.getProperty(DOMAIN_URL_PARAM_NAME);
    if (StringUtils.isBlank(domain)) {
      return DEFAULT_DOMAIN_NAME;
    } else {
      return domain.replace("https://", "")
                   .replace("http://", "")
                   .replaceAll("(:\\d*)?/?", "");
    }
  }

  private String getFullDomainUrl() {
    String domain = System.getProperty(DOMAIN_URL_PARAM_NAME);
    if (StringUtils.isBlank(domain)) {
      return "http://" + DEFAULT_DOMAIN_NAME + ":8080";
    } else {
      return domain.replaceAll("(https?://)([^:/]*)(:\\d*)?(.*)", "$1$2$3");
    }
  }

  private InputStream getUploadDataAsStream(String uploadId) throws FileNotFoundException {
    UploadResource uploadResource = uploadService.getUploadResource(uploadId);
    if (uploadResource == null) {
      return null;
    } else {
      try {// NOSONAR
        return new FileInputStream(new File(uploadResource.getStoreLocation()));
      } finally {
        uploadService.removeUploadResource(uploadId);
      }
    }
  }

  private <T extends BrandingFile> T retrieveStoredBrandingFile(long imageId, T brandingFile) throws FileStorageException {
    FileItem fileItem = fileService.getFile(imageId);
    if (fileItem != null) {
      brandingFile.setData(fileItem.getAsByte());
      brandingFile.setSize(fileItem.getFileInfo().getSize());
      brandingFile.setUpdatedDate(fileItem.getFileInfo().getUpdatedDate().getTime());
      brandingFile.setFileId(imageId);
    }
    return brandingFile;
  }

  /**
   * @param dimensions the size asked, or blank
   * @return the side of the square served for it, 0 when no size is asked
   */
  private int getServedIconSide(String dimensions) {
    if (StringUtils.isBlank(dimensions)) {
      return 0;
    }
    Matcher matcher = ICON_SIZE_PATTERN.matcher(dimensions);
    if (!matcher.matches()) {
      throw new InvalidIconSizeException(INVALID_ICON_SIZE_MESSAGE);
    }
    BigInteger width = new BigInteger(matcher.group(1));
    BigInteger height = new BigInteger(matcher.group(2));
    if (width.signum() == 0 || height.signum() == 0) {
      throw new InvalidIconSizeException(INVALID_ICON_SIZE_MESSAGE);
    }
    BigInteger asked = width.max(height);
    return Arrays.stream(ICON_SIZES)
                 .filter(side -> asked.compareTo(BigInteger.valueOf(side)) <= 0)
                 .findFirst()
                 .orElse(ICON_SIZES[ICON_SIZES.length - 1]);
  }

  @SneakyThrows
  @SuppressWarnings("unchecked")
  private <T extends BrandingFile> T getBrandingFileThumbnail(BrandingFile brandingFile,
                                                              int side) {
    if (side == 0) {
      return (T) brandingFile;
    } else if (brandingFile == null) {
      return null;
    } else {
      brandingFile = brandingFile.cloneFile();
      FileItem fileItem = fileService.getFile(brandingFile.getFileId());
      if (fileItem == null || fileItem.getAsByte() == null) {
        return null;
      }

      FileItem thumbnailFileItem = imageThumbnailService.getOrCreateThumbnail(this::scaleImage,
                                                                              fileItem,
                                                                              side,
                                                                              side);
      brandingFile.setFileId(thumbnailFileItem.getFileInfo().getId());
      try (InputStream inputStream = thumbnailFileItem.getAsStream()) {
        brandingFile.setData(IOUtils.toByteArray(inputStream));
      }
      return (T) brandingFile;
    }
  }

  private byte[] scaleImage(byte[] image, int width, int height, boolean fitExact, boolean ultraQuality) throws Exception {
    byte[] bytes = imageResizeService.scaleImage(image, width, height, true, true);
    try {
      // Ensure to have a png thumbnail file
      bytes = convertToPng(bytes);
    } catch (Exception e) {
      if (LOG.isDebugEnabled()) {
        LOG.warn("Error converting image to png. Use original content", e);
      } else {
        LOG.warn("Error converting image to png. Use original content. Error: {}", e.getMessage());
      }
    }
    return bytes;
  }

  private String getPropertyValue(String key) {
    return getPropertyValue(key, null);
  }

  private Long getPropertyValueLong(String key) {
    String value = getPropertyValue(key, null);
    return StringUtils.isBlank(value) ? null : Long.parseLong(value);
  }

  private String getPropertyValue(String key, String defaultValue) {
    SettingValue<?> value = settingService.get(Context.GLOBAL,
                                               Scope.GLOBAL,
                                               key);
    if (value != null
        && value.getValue() != null
        && StringUtils.isNotBlank(value.getValue().toString())) {
      return value.getValue().toString();
    } else {
      return defaultValue;
    }
  }

  private void updatePropertyValue(String key, String value, boolean updateLastUpdatedTime) {
    if (StringUtils.isBlank(value)) {
      settingService.remove(Context.GLOBAL, Scope.GLOBAL, key);
    } else {
      settingService.set(Context.GLOBAL, Scope.GLOBAL, key, SettingValue.create(value));
    }
    if (updateLastUpdatedTime) {
      refreshManifest();
    }
  }

  private void validateCSSInputs(PwaManifestUpdate manifest) {
    Arrays.asList(manifest.getBackgroundColor(),
                  manifest.getThemeColor())
          .forEach(this::validateCSSStyleValue);
  }

  private void validateCSSStyleValue(String value) {
    if (StringUtils.isNotBlank(value)
        && (value.contains("javascript") || value.contains("eval"))) {
      throw new IllegalArgumentException(String.format("Invalid css value input %s",
                                                       value));
    }
  }

  private void updateNativeAppPushChannelStatus() {
    AbstractChannel channel = channelManager.getChannel(ChannelKey.key(DEPRECATED_PUSH_CHANNEL_ID));
    if (channel != null) {
      channel.setEnabled(!pwaManifest.isEnabled());
    }
  }

  public ManifestIcon getMonochromeIcon() {
    BrandingFile icon = getSmallIcon();
    if (icon == null) {
      return null;
    }
    ManifestIcon monochrome = this.monochromeIcon;
    if (monochrome == null || monochrome.getFileId() != icon.getFileId()) {
      try {
        // a new array: the small icon keeps its own bytes, it is served as it is
        monochrome = new ManifestIcon(null,
                                      icon.getSize(),
                                      convertToMonochrome(icon.getData()),
                                      icon.getUpdatedDate(),
                                      icon.getFileId());
        this.monochromeIcon = monochrome;
      } catch (Exception e) {
        LOG.error("Can't convert smallIcon to Monochrome", e);
      }
    }
    return monochrome;
  }

  @SneakyThrows
  public byte[] convertToMonochrome(byte[] inputBytes) {
    BufferedImage input;

    try (ByteArrayInputStream bais = new ByteArrayInputStream(inputBytes)) {
      input = ImageIO.read(bais);
    }

    if (input == null) {
      throw new IllegalArgumentException("Not valid Image");
    }

    int width = input.getWidth();
    int height = input.getHeight();

    BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

    int tolerance = 240; // seuil pour détecter le blanc

    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {

        int rgba = input.getRGB(x, y);
        Color color = new Color(rgba, true);

        int r = color.getRed();
        int g = color.getGreen();
        int b = color.getBlue();
        int alpha = color.getAlpha();

        // white background -> transparent
        if (r >= tolerance && g >= tolerance && b >= tolerance) {
          output.setRGB(x, y, 0x00000000);
          continue;
        }

        // visible pixel => white
        if (alpha > 50) {
          output.setRGB(x, y, new Color(255, 255, 255, alpha).getRGB());
        } else {
          output.setRGB(x, y, 0x00000000);
        }
      }
    }

    try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
      ImageIO.write(output, "png", baos);
      return baos.toByteArray();
    }

  }

  private byte[] convertToPng(byte[] inputBytes) throws IOException {
    BufferedImage input;

    try (ByteArrayInputStream bais = new ByteArrayInputStream(inputBytes)) {
      input = ImageIO.read(bais);
    }

    if (input == null) {
      throw new IllegalArgumentException("Not a valid image");
    }

    BufferedImage output = new BufferedImage(input.getWidth(),
                                             input.getHeight(),
                                             BufferedImage.TYPE_INT_ARGB);

    Graphics2D graphics = output.createGraphics();
    try {
      graphics.drawImage(input, 0, 0, null);
    } finally {
      graphics.dispose();
    }

    try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
      ImageIO.write(output, "png", baos);
      return baos.toByteArray();
    }
  }
}
