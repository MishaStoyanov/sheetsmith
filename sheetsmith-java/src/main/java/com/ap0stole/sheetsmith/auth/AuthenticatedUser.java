package com.ap0stole.sheetsmith.auth;

/**
 * The caller, as the access token described them. The id is what everything downstream uses; the
 * name is carried only so the UI can say hello without another round trip.
 *
 * @param viaKey a program with an API key rather than the person: it has an ordinary user's rights
 */
public record AuthenticatedUser(Long id, String name, boolean viaKey) {

    public AuthenticatedUser(Long id, String name) {
        this(id, name, false);
    }
}
