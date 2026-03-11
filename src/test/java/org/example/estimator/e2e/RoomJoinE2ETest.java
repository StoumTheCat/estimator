package org.example.estimator.e2e;

import io.github.bonigarcia.wdm.WebDriverManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("e2e")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RoomJoinE2ETest {

    @LocalServerPort
    private int port;

    private WebDriver driver;

    @BeforeEach
    void setUp() {
        WebDriverManager.chromedriver().setup();
        ChromeOptions options = new ChromeOptions();
        options.addArguments("--headless=new", "--no-sandbox", "--disable-dev-shm-usage");
        driver = new ChromeDriver(options);
        driver.manage().timeouts().implicitlyWait(Duration.ofSeconds(5));
    }

    @AfterEach
    void tearDown() {
        if (driver != null) {
            driver.quit();
        }
    }

    @Test
    void openRoomByLinkAndJoin() {
        String room = "team-" + UUID.randomUUID().toString().substring(0, 8);
        driver.get("http://localhost:" + port + "/?room=" + room);

        WebElement roomInput = driver.findElement(By.id("room-input"));
        assertTrue(roomInput.getAttribute("value").contains(room));

        driver.findElement(By.id("nickname-input")).sendKeys("alice");
        driver.findElement(By.id("join-room-btn")).click();

        WebElement roomTitle = driver.findElement(By.id("room-title"));
        assertTrue(roomTitle.getText().toLowerCase().contains(room));
    }
}
