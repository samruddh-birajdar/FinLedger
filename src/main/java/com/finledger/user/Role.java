package com.finledger.user;

/** USER: manages their own wallet and payments. ADMIN: operations staff (users, deposits, reconciliation, reports). */
public enum Role {
    USER, ADMIN;

    public String authority() { return "ROLE_" + name(); }
}
