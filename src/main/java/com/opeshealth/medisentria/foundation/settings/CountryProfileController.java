package com.opeshealth.medisentria.foundation.settings;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public facts about this installation (who the controller is, which country). Open without sign-in so the privacy notice can show them; holds no secret and no personal records. */
@RestController
class CountryProfileController {
    @GetMapping("/api/v1/public/profile") CountryProfile.Profile profile() { return CountryProfile.current(); }
}
