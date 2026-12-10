package org.example.estimator.e2e;

import io.github.bonigarcia.wdm.WebDriverManager;
import org.example.estimator.core.EstimatorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("e2e")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RoomJoinE2ETest {

    @LocalServerPort
    private int port;

    @Autowired
    private EstimatorService estimatorService;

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

    @Test
    void remembersLoginInCookiesAndLetsInviteOverrideRoom() {
        String home = "http://localhost:" + port + "/";
        String room = "room-" + UUID.randomUUID().toString().substring(0, 8);
        String nickname = "Алиса + =";
        driver.get(home + "?room=" + room);
        driver.findElement(By.id("nickname-input")).sendKeys(nickname);
        driver.findElement(By.id("join-room-btn")).click();
        driver.findElement(By.id("room-title"));

        assertNotNull(driver.manage().getCookieNamed("estimator.nickname").getExpiry());
        assertEquals(room, driver.manage().getCookieNamed("estimator.roomName").getValue());

        driver.get(home);
        assertEquals(nickname, driver.findElement(By.id("nickname-input")).getDomProperty("value"));
        assertEquals(room, driver.findElement(By.id("room-input")).getDomProperty("value"));

        driver.get(home + "?room=other-room");
        assertEquals(nickname, driver.findElement(By.id("nickname-input")).getDomProperty("value"));
        assertEquals("other-room", driver.findElement(By.id("room-input")).getDomProperty("value"));
        assertEquals(room, driver.manage().getCookieNamed("estimator.roomName").getValue());
    }

    @Test
    void highlightsPrivateVoteAndShowsPercentagesForTheFullScale() {
        String room = "team-" + UUID.randomUUID().toString().substring(0, 8);
        String bob = estimatorService.joinRoom(room, "bob").participantId();
        estimatorService.joinRoom(room, "carol");
        estimatorService.addTask(room, bob, "Estimate this task", "");
        estimatorService.submitVote(room, bob, "8");

        driver.get("http://localhost:" + port + "/?room=" + room);
        driver.findElement(By.id("nickname-input")).sendKeys("alice");
        driver.findElement(By.id("join-room-btn")).click();
        driver.findElement(By.xpath("//div[@class='cards']/button[normalize-space()='5']")).click();

        WebDriverWait wait = new WebDriverWait(driver, Duration.ofSeconds(5));
        By selected = By.cssSelector(".cards button.selected");
        assertEquals("5", wait.until(ExpectedConditions.visibilityOfElementLocated(selected)).getText());
        assertTrue(driver.findElements(By.cssSelector(".histogram-vertical")).isEmpty());

        driver.findElement(By.xpath("//button[normalize-space()='Reveal']")).click();
        List<WebElement> bars = wait.until(ExpectedConditions.numberOfElementsToBe(
                By.cssSelector(".histogram-vertical .bar-col"), 9));
        assertEquals(List.of("1", "2", "3", "5", "8", "13", "21", "?", "☕"),
                bars.stream().map(bar -> bar.findElement(By.className("bar-label")).getText()).toList());
        assertEquals(List.of("0%", "0%", "0%", "50%", "50%", "0%", "0%", "0%", "0%"),
                bars.stream().map(bar -> bar.findElement(By.className("bar-count")).getText()).toList());

        driver.findElement(By.xpath("//button[normalize-space()='Reset']")).click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(selected));
    }
}
