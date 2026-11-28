package org.lamina.backend

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class LaminaBackendApplication

fun main(args: Array<String>) {
    runApplication<LaminaBackendApplication>(*args)
}
