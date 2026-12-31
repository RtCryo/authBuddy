package com.homebuddy.auth.account;

/** Successful register or sign-in response. The session travels in the cookie only. */
public record AuthResponse(String email) {}
