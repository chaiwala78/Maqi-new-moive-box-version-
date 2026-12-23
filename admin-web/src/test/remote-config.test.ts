import { describe, expect, it } from "vitest";
import { REMOTE_CONFIG_DEFAULTS, validateRemoteConfig } from "@/services/remote-config";

describe("remote config", () => {
  it("keeps the Firebase key names", () => {
    expect(Object.keys(REMOTE_CONFIG_DEFAULTS).sort()).toEqual([
      "active_worker_priority",
      "announcement_enabled",
      "announcement_id",
      "announcement_message",
      "announcement_title",
      "backup_worker_url",
      "feature_anime_enabled",
      "feature_downloader_enabled",
      "feature_support_banner_enabled",
      "feature_watchlist_sync_enabled",
      "force_update",
      "instagram_url",
      "maintenance_message",
      "maintenance_mode",
      "minimum_app_version",
      "moviebox_engine_mode",
      "moviebox_fastapi_url",
      "moviebox_h5_origin",
      "moviebox_mirror_hosts",
      "moviebox_mobile_hosts",
      "moviebox_referer",
      "share_message",
      "share_url",
      "support_banner_text",
      "support_banner_url",
      "support_url",
      "telegram_url",
      "update_url",
    ]);
  });
  it("rejects a bad version", () => {
    expect(validateRemoteConfig({ ...REMOTE_CONFIG_DEFAULTS, minimum_app_version: "abc" }).minimum_app_version).toBeTruthy();
  });
  it("rejects non-https update url", () => {
    expect(validateRemoteConfig({ ...REMOTE_CONFIG_DEFAULTS, update_url: "http://x.com" }).update_url).toBeTruthy();
  });
});
