// Ported from naczo5/Account-Switcher-with-Cookies (LGPL-3.0) for Mew Client 1.8.9.
// Upstream path: src/1.8.9-shared/java/ru/vidtu/iasfork/cookie/CookieAuthException.java
package me.eldodebug.soar.management.account.cookie;

/**
 * Cookie import failure with optional lang key for UI.
 */
public class CookieAuthException extends Exception {
    private static final long serialVersionUID = 1L;
    private final String langKey;

    public CookieAuthException(String message) {
        this(message, null);
    }

    public CookieAuthException(String message, String langKey) {
        super(message);
        this.langKey = langKey;
    }

    public String langKey() {
        return langKey;
    }
}
