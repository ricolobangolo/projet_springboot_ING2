package com.ing2.dining.philosopher.web;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ing2.dining.common.protocol.TokenRequest;
import com.ing2.dining.common.protocol.TokenTransfer;
import com.ing2.dining.philosopher.token.TokenProtocol;
import com.ing2.dining.philosopher.token.TokenStateView;

/**
 * Points d'entree du protocole distribue a jetons (section 3.3).
 *
 * <p>Ces endpoints sont appeles par les autres philosophes : ils constituent le
 * transport HTTP des messages du protocole.
 */
@RestController
@RequestMapping("/api/token")
public class TokenController {

    private final TokenProtocol protocol;

    public TokenController(TokenProtocol protocol) {
        this.protocol = protocol;
    }

    /** Reception d'une demande diffuse par un pair. */
    @PostMapping("/request")
    public ResponseEntity<Map<String, Object>> request(@RequestBody TokenRequest request) {
        boolean accepted = protocol.receiveRequest(request);
        return ResponseEntity.ok(Map.of(
                "accepted", accepted,
                "duplicate", !accepted,
                "receiver", protocol.view().philosopherId()));
    }

    /** Reception d'un jeton transfere par un pair. */
    @PostMapping("/transfer")
    public ResponseEntity<Map<String, Object>> transfer(@RequestBody TokenTransfer transfer) {
        boolean accepted = protocol.receiveTransfer(transfer);
        return ResponseEntity.ok(Map.of(
                "accepted", accepted,
                "forkId", transfer.forkId(),
                "receiver", protocol.view().philosopherId()));
    }

    @GetMapping("/state")
    public TokenStateView state() {
        return protocol.view();
    }

    @PostMapping("/reset")
    public TokenStateView reset() {
        protocol.reset();
        return protocol.view();
    }
}
