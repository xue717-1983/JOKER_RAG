package com.dong.jokerrag.auth.model.vo;

import com.dong.jokerrag.auth.service.AuthService.AuthTokens;
import com.dong.jokerrag.identity.service.CurrentUserService;

public record AuthTokensResponse(
        String accessToken,
        CurrentUserProfileResponse currentUser
) {

    public static AuthTokensResponse from(AuthTokens tokens, CurrentUserService.CurrentUser currentUser) {
        return new AuthTokensResponse(tokens.accessToken(), CurrentUserProfileResponse.from(currentUser));
    }
}
