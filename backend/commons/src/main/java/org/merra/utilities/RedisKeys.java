package org.merra.utilities;

import java.time.Duration;

public class RedisKeys {
    // prevent instantiation
    private RedisKeys() {
    }

    public static final Duration CONSTANT_DURATION = Duration.ofHours(4);
    public static final Duration EPHEMERAL_DURATION = Duration.ofHours(1);

    public static final String PRINCIPAL_PREFIX = "principal:";
    public static final String PRINCIPAL_ACCOUNT_SETTINGS_PREFIX = "principal_account_settings:";
    public static final String ACCOUNT_CATEGORIES = "account_categories";
    public static final String ORGANIZATION_TYPES = "organization_types";
    public static final String ORGANIZATION_METADATA = "organization_metadata";
    public static final String COUNTRY_METADATA = "country_metadata";
    public static final String INVOICE_METADATA = "invoice_metadata";
    public static final String TENANT_INFO_PREFIX = "tenant_info:";
    public static final String ORG_MEMBER_ROLE_PREFIX = "org_member_role:";
    public static final String BLACKLIST_TOKEN_PREFIX = "blacklist:";
    public static final String USER_LOGOUT_EPOCH_PREFIX = "user_epoch:";

    public static String getPrincipalKey(Object userId) {
        return PRINCIPAL_PREFIX + userId;
    }

    public static String getPrincipalSettingsKey(Object userId) {
        return PRINCIPAL_ACCOUNT_SETTINGS_PREFIX + userId;
    }

    public static String getTenantInfoKey(Object orgId) {
        return TENANT_INFO_PREFIX + orgId;
    }

    public static String getOrgMemberRoleKey(Object userId, Object orgId) {
        return ORG_MEMBER_ROLE_PREFIX + userId + ":" + orgId;
    }

    public static String getBlacklistKey(String token) {
        return BLACKLIST_TOKEN_PREFIX + token;
    }

    public static String getUserLogoutEpochKey(String email) {
        return USER_LOGOUT_EPOCH_PREFIX + (email != null ? email.toLowerCase().trim() : "");
    }
}
