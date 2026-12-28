package com.aboadam.appstore;

final class DownloadTaskIds {
    private DownloadTaskIds() {}
    static String stateName(String packageName) {
        String safe = packageName == null ? "unknown" : packageName.replaceAll("[^A-Za-z0-9._-]", "_");
        return "download_state_" + safe;
    }
    static String workName(String packageName) { return "app-download-" + packageName; }
    static int notificationId(String packageName) {
        return 74000 + (packageName == null ? 0 : (packageName.hashCode() & 0x3fff));
    }
}