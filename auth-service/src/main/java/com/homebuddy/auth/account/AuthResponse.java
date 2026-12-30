package com.homebuddy.auth.account;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Successful register or sign-in response.
 *
 * @param token left out when the request started a session
 */
public record AuthResponse(@JsonInclude(JsonInclude.Include.NON_NULL) String token, String email) {}
