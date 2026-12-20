package com;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.storage-dir=./target/context-test-storage")
class AppApplicationTests {

    @Test
    void contextLoads() {
    }

}
