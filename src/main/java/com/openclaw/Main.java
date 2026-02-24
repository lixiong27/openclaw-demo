package com.openclaw;

import com.openclaw.gateway.auth.AuthMode;
import com.openclaw.gateway.server.WebSocketServer;

import java.util.Scanner;

public class Main {

    private static final int DEFAULT_PORT = 18789;

    public static void main(String[] args) {
        System.out.println("========================================");
        System.out.println("OpenClaw Java Demo - Module 2");
        System.out.println("Protocol Layer + Auth Layer");
        System.out.println("========================================");
        System.out.println();

        int port = DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Invalid port number, using default: " + DEFAULT_PORT);
            }
        }

        AuthMode authMode = AuthMode.NONE;
        String authToken = null;

        if (args.length > 1) {
            String modeArg = args[1].toLowerCase();
            if ("token".equals(modeArg)) {
                authMode = AuthMode.TOKEN;
                if (args.length > 2) {
                    authToken = args[2];
                }
            } else if ("none".equals(modeArg)) {
                authMode = AuthMode.NONE;
            } else {
                System.err.println("Unknown auth mode: " + args[1] + ", using default: none");
                authMode = AuthMode.NONE;
            }

            if (authMode == AuthMode.TOKEN && args.length > 2 && args[2] == null) {
                System.err.println("Token mode requires auth token parameter");
                System.err.println("Usage: java -jar openclaw-java-demo.jar [port] [mode] [token]");
                System.err.println("  mode: token | none (default: none)");
                System.err.println("  token: required when mode=token");
                System.exit(1);
                return;
            } else if (authMode == AuthMode.TOKEN) {
                System.out.println("Auth mode: token");
                System.out.println("Token: " + authToken);
            } else {
                System.out.println("Auth mode: none (no auth required)");
            }
        }

        WebSocketServer server = new WebSocketServer(port, "openclaw-demo", "/ws", authMode, authToken);

        try {
            server.start();

            System.out.println();
            System.out.println("Server started successfully!");
            System.out.println("  WebSocket: ws://localhost:" + port + "/ws");
            System.out.println("  Demo page: http://localhost:" + port + "/");
            System.out.println("  Auth mode: " + server.getAuthService().getAuthMode());
            System.out.println();
            System.out.println("Type 'quit' to exit");
            System.out.println("----------------------------------------");

            Scanner scanner = new Scanner(System.in);
            try {
                while (true) {
                    String input = scanner.nextLine().trim();
                    if ("quit".equalsIgnoreCase(input)) {
                        break;
                    }
                }
            } catch (java.util.NoSuchElementException e) {
                // Non-interactive environment (no stdin available)
                System.out.println("Running in non-interactive mode. Press Ctrl+C to stop.");
                // Keep server running indefinitely
                while (server.isRunning()) {
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }

            System.out.println("Stopping server...");
            server.stop();

        } catch (Exception e) {
            System.err.println("Failed to start server: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
