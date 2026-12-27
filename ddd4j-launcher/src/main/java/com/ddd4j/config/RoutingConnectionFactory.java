package com.ddd4j.config;

import com.ddd4j.domain.datasource.DataSourceRoute;
import io.r2dbc.spi.Connection;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.ConnectionFactoryMetadata;
import org.reactivestreams.Publisher;
import reactor.core.publisher.Mono;

public class RoutingConnectionFactory implements ConnectionFactory {

    private final ConnectionFactory readFactory;

    private final ConnectionFactory writeFactory;

    public RoutingConnectionFactory(ConnectionFactory readFactory, ConnectionFactory writeFactory) {
        this.readFactory = readFactory;
        this.writeFactory = writeFactory;
    }

    @Override
    public Publisher<? extends Connection> create() {
        return Mono.deferContextual(context -> {
            ConnectionFactory target = DataSourceRoute.isWrite(context) ? writeFactory : readFactory;
            return Mono.from(target.create());
        });
    }

    @Override
    public ConnectionFactoryMetadata getMetadata() {
        return readFactory.getMetadata();
    }
}
