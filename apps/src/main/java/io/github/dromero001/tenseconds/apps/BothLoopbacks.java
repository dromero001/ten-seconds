package io.github.dromero001.tenseconds.apps;

import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import org.apache.catalina.connector.Connector;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * This computer answers at 127.0.0.1 and at ::1. Browsers try the second one first for "localhost", and with nobody there Windows takes
 * two seconds to say so: a fifth of all the time a payment has.
 */
@Configuration(proxyBeanMethods = false)
public class BothLoopbacks {

    private static final String IPV6 = "::1";

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> alsoOnIpv6(@Value("${server.address:}") String address,
                                                                       @Value("${server.port}") int port) {
        return factory -> {
            if (address.equals("127.0.0.1") && hasIpv6()) {
                Connector connector = new Connector();
                connector.setPort(port);
                connector.setProperty("address", IPV6);
                factory.addAdditionalConnectors(connector);
            }
        };
    }

    private static boolean hasIpv6() {
        try {
            return NetworkInterface.getByInetAddress(InetAddress.getByName(IPV6)) != null;
        } catch (IOException e) {
            return false;
        }
    }
}
