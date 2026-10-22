package com.ing2.dining.philosopher.strategy;

import java.util.List;

import org.springframework.stereotype.Component;

import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.token.TokenProtocol;

/**
 * Acces aux fourchettes par le protocole distribue a jetons (section 3.3).
 */
@Component
public class TokenStrategy implements EatingStrategy {

    private final TokenProtocol protocol;

    public TokenStrategy(TokenProtocol protocol) {
        this.protocol = protocol;
    }

    @Override
    public EatingMode mode() {
        return EatingMode.TOKEN;
    }

    @Override
    public boolean acquire(List<Integer> forks) {
        return protocol.acquire(forks);
    }

    @Override
    public void release(List<Integer> forks) {
        protocol.release();
    }
}
