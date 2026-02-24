#!/bin/bash

cd "$(dirname "$0")"
java -cp target/openclaw-java-demo-0.1.0-SNAPSHOT-jar-with-dependencies.jar com.openclaw.demo.WebSocketClientDemo
