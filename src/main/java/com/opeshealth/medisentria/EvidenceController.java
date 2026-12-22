package com.opeshealth.medisentria;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class EvidenceController {
    private final EvidenceService service;
    EvidenceController(EvidenceService service){this.service=service;}
    @PostMapping("/episodes/{episodeId}/evidence") EvidenceService.Evidence append(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID episodeId,@RequestBody EvidenceService.Command command){ return service.append(Principal.from(jwt),episodeId,command); }
    @GetMapping("/episodes/{episodeId}") List<EvidenceService.Evidence> history(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID episodeId){return service.history(Principal.from(jwt),episodeId);}
    @GetMapping("/snapshot") EvidenceService.Snapshot snapshot(@AuthenticationPrincipal Jwt jwt){return service.snapshot(Principal.from(jwt));}
}
