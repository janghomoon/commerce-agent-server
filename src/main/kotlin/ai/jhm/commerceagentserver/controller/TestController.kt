package ai.jhm.commerceagentserver.controller

import org.springframework.context.annotation.Profile
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@Profile("local", "test")
@RestController
class TestController {
    @GetMapping("/test")
    fun test() = mapOf("message" to "spring controller 확인")
}
