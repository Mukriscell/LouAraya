package cl.duoc.louaraya.common;

public record Profile(
        long id,
        String name,
        String alias,
        Role role,
        int avatar,
        String contact,
        boolean notificationsEnabled,
        String preferredCategory,
        String avatarImageReference
) {
    public Profile(long id, String name, String alias, Role role, int avatar, String contact,
                   boolean notificationsEnabled, String preferredCategory) {
        this(id, name, alias, role, avatar, contact, notificationsEnabled, preferredCategory, null);
    }

    public enum Role { CLIENT, ADMIN, CATALOG_MANAGER, STOCK_MANAGER }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean canManageCatalog() {
        return isAdmin() || role == Role.CATALOG_MANAGER;
    }

    public boolean canManageStock() {
        return isAdmin() || role == Role.STOCK_MANAGER;
    }

    public boolean canAccessRequests() {
        return isAdmin() || role == Role.CLIENT;
    }

    public void requireCatalogManager() {
        require(canManageCatalog());
    }

    public void requireStockManager() {
        require(canManageStock());
    }

    public void requireRequestAccess() {
        require(canAccessRequests());
    }

    public void requireAdmin() {
        require(isAdmin());
    }

    public void requireClient() {
        require(role == Role.CLIENT);
    }

    private static void require(boolean allowed) {
        if (!allowed) {
            throw ApiFailure.forbidden();
        }
    }
}
