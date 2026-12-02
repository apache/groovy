/*
 *  Licensed to the Apache Software Foundation (ASF) under one
 *  or more contributor license agreements.  See the NOTICE file
 *  distributed with this work for additional information
 *  regarding copyright ownership.  The ASF licenses this file
 *  to you under the Apache License, Version 2.0 (the
 *  "License"); you may not use this file except in compliance
 *  with the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package groovy.grape.maven

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import groovy.transform.CompileStatic

import java.util.concurrent.CopyOnWriteArrayList

/**
 * A Maven repository served over HTTP on the loopback interface, from a directory.
 * It can require basic authentication, and it serves requests sent to it as a proxy,
 * which name the target host in an absolute URI, from the same directory.
 */
@CompileStatic
final class RepositoryServer implements Closeable {
    private final File root
    private final String expectedAuthorization
    private final HttpServer server
    /** The URIs of the requests received, as sent by the client. */
    final List<String> requests = new CopyOnWriteArrayList<>()

    RepositoryServer(File root, String username = null, String password = null) {
        this.root = root.canonicalFile
        this.expectedAuthorization = username == null ? null
            : 'Basic ' + "${username}:${password}".toString().bytes.encodeBase64().toString()
        server = HttpServer.create(new InetSocketAddress(InetAddress.loopbackAddress, 0), 0)
        server.createContext('/') { HttpExchange exchange -> handle(exchange) }
        server.start()
    }

    /** The root of the repository. */
    String getUrl() {
        "http://127.0.0.1:${server.address.port}/"
    }

    int getPort() {
        server.address.port
    }

    private void handle(HttpExchange exchange) {
        try {
            requests << exchange.requestURI.toString()
            if (expectedAuthorization != null && exchange.requestHeaders.getFirst('Authorization') != expectedAuthorization) {
                exchange.responseHeaders.add('WWW-Authenticate', 'Basic realm="grape"')
                exchange.sendResponseHeaders(401, -1)
                return
            }
            File file = new File(root, exchange.requestURI.path).canonicalFile
            if (!file.path.startsWith(root.path) || !file.isFile()) {
                exchange.sendResponseHeaders(404, -1)
                return
            }
            if (exchange.requestMethod == 'HEAD') {
                exchange.responseHeaders.add('Content-Length', String.valueOf(file.length()))
                exchange.sendResponseHeaders(200, -1)
                return
            }
            exchange.sendResponseHeaders(200, file.length())
            exchange.responseBody.withStream { OutputStream out -> out << file.bytes }
        } finally {
            exchange.close()
        }
    }

    @Override
    void close() {
        server.stop(0)
    }
}
