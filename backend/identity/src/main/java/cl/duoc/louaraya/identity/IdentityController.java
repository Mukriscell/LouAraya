package cl.duoc.louaraya.identity;

import cl.duoc.louaraya.common.Profile;
import cl.duoc.louaraya.common.JpegPhoto;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class IdentityController {
    private final IdentityService identity;

    IdentityController(IdentityService identity) {
        this.identity = identity;
    }

    @PostMapping("/auth/login")
    IdentityService.Session login(@RequestBody IdentityService.Login credentials) {
        return identity.login(credentials);
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    IdentityService.Session register(@RequestBody IdentityService.Registration registration) {
        return identity.register(registration);
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        identity.logout(authorization);
    }

    @PostMapping("/auth/recovery-code")
    ResponseEntity<IdentityService.RecoveryCode> recoveryCode(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(identity.generateRecoveryCode(authorization));
    }

    @PostMapping("/auth/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetPassword(@RequestBody IdentityService.PasswordReset input) {
        identity.resetPassword(input);
    }

    @GetMapping("/profiles/me")
    Profile profile(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return identity.profile(authorization);
    }

    @GetMapping(value = "/profiles/me/photo", produces = MediaType.IMAGE_JPEG_VALUE)
    ResponseEntity<byte[]> photo(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return JpegPhoto.response(identity.profilePhoto(authorization));
    }

    @PatchMapping("/profiles/me")
    Profile update(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                   @RequestBody JsonNode updates) {
        return identity.update(authorization, updates);
    }
}
