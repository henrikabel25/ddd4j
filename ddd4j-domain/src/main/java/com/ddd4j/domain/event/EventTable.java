package com.ddd4j.domain.event;

public record EventTable(String businessTable, String eventTable) {

    public static final EventTable SYS_POST = new EventTable("sys_post", "event_sys_post");

    public static final EventTable REQUEST_ID = new EventTable("event_request", "event_request");

    public static final EventTable SYS_DICT = new EventTable("sys_dict", "event_sys_dict");

    public static final EventTable SYS_DICT_ITEM = new EventTable("sys_dict_item", "event_sys_dict_item");

    public static final EventTable SYS_USER = new EventTable("sys_user", "event_sys_user");

    public static final EventTable SYS_USER_ROLE = new EventTable("sys_user_role", "event_sys_user_role");

    public static final EventTable SYS_USER_POST = new EventTable("sys_user_post", "event_sys_user_post");

    public static final EventTable SYS_ROLE = new EventTable("sys_role", "event_sys_role");

    public static final EventTable SYS_MENU = new EventTable("sys_menu", "event_sys_menu");

    public static final EventTable PERMISSION_ROW = new EventTable("permission_row", "event_permission_row");

    public static final EventTable PERMISSION_SCOPE = new EventTable("permission_scope", "event_permission_scope");

    public static final EventTable PERMISSION_COLUMN = new EventTable("permission_column", "event_permission_column");
}
