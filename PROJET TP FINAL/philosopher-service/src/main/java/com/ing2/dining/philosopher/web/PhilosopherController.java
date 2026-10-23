package com.ing2.dining.philosopher.web;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ing2.dining.philosopher.config.EatingMode;
import com.ing2.dining.philosopher.config.PhilosopherProperties;
import com.ing2.dining.philosopher.runtime.PhilosopherAgent;
import com.ing2.dining.philosopher.runtime.PhilosopherStatus;

/**
 * API de pilotage d'un philosophe.
 */
@RestController
@RequestMapping("/api/philosopher")
public class PhilosopherController {

    private final PhilosopherAgent agent;
    private final PhilosopherProperties properties;

    public PhilosopherController(PhilosopherAgent agent, PhilosopherProperties properties) {
        this.agent = agent;
        this.properties = properties;
    }

    @GetMapping
    public PhilosopherStatus status() {
        return agent.status();
    }

    @GetMapping("/state")
    public Map<String, Object> state() {
        PhilosopherStatus status = agent.status();
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("philosopherId", status.philosopherId());
        state.put("state", status.state());
        state.put("mode", status.mode());
        state.put("running", status.running());
        state.put("forks", status.forks());
        return state;
    }

    @PostMapping("/start")
    public PhilosopherStatus start() {
        agent.start();
        return agent.status();
    }

    @PostMapping("/stop")
    public PhilosopherStatus stop() {
        agent.stop();
        return agent.status();
    }

    @PostMapping("/mode")
    public PhilosopherStatus mode(@RequestParam EatingMode mode) {
        agent.switchMode(mode);
        return agent.status();
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("philosopherId", properties.id());
        config.put("mode", agent.currentMode().name());
        config.put("forkCount", properties.forkCount());
        config.put("wantedForks", properties.wantedForks());
        config.put("ownedFork", properties.ownedForkId());
        config.put("peers", properties.peers());
        config.put("monitorUrl", properties.monitorUrl());
        config.put("supervisorUrl", properties.supervisorUrl());
        config.put("coordinationUrl", properties.coordinationUrl());
        config.put("autoStart", properties.autoStart());
        config.put("kafkaEnabled", properties.kafkaEnabled());
        return config;
    }
}
