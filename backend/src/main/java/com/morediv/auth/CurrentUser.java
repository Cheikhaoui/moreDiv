package com.morediv.auth;

/**
 * The user the current request acts for. Other features depend only on this interface,
 * so swapping the dev stand-in for a JWT-backed implementation later touches nothing else.
 */
public interface CurrentUser {

    long id();
}
