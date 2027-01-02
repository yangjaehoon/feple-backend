package com.feple.feple_backend.user.entity;

/** @param supportsBadge {@link UserDeviceToken#isSupportsBadge()} 참고 */
public record DeviceTokenRegistration(String token, String platform, String language, boolean supportsBadge) {
}
