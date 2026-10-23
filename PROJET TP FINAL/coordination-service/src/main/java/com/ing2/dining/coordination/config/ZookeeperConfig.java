package com.ing2.dining.coordination.config;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.ExponentialBackoffRetry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Client ZooKeeper (Apache Curator) active uniquement avec
 * {@code app.coordination.backend=zookeeper}.
 */
@Configuration
@ConditionalOnProperty(name = "app.coordination.backend", havingValue = "zookeeper")
public class ZookeeperConfig {

    @Bean(destroyMethod = "close")
    public CuratorFramework curatorFramework(CoordinationProperties properties) {
        CuratorFramework client = CuratorFrameworkFactory.builder()
                .connectString(properties.connectString())
                .namespace(properties.namespace())
                .retryPolicy(new ExponentialBackoffRetry(properties.baseSleepMs(), properties.maxRetries()))
                .build();
        client.start();
        return client;
    }
}
