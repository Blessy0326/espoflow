package io.github.espoflow.voice;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.util.regex.Pattern;

/**
 * Operates the EspoCRM web UI the way a person would: it logs in, opens the Contact form, types the
 * values and clicks Save. It uses no API, so it works on any EspoCRM site, including the public
 * demo.
 */
public final class EspoBrowserAgent implements AutoCloseable {

  private static final Pattern RECORD_URL = Pattern.compile(".*#Contact/view/([A-Za-z0-9]+).*");

  private String baseUrl;
  private final Playwright playwright;
  private final Browser browser;
  private final Page page;

  /** Result of a created record. */
  public record CreatedRecord(String id, String url, String displayedName) {}

  /** Thrown when EspoCRM rejects a value in the form, such as an invalid phone number. */
  public static final class ValidationException extends RuntimeException {
    ValidationException(String message) {
      super("EspoCRM rejected the form: " + message + ". Nothing was saved.");
    }
  }

  /** Thrown when EspoCRM warns that the contact may already exist. */
  public static final class DuplicateException extends RuntimeException {
    DuplicateException() {
      super("EspoCRM found a possible duplicate of this contact. Nothing was saved.");
    }
  }

  public EspoBrowserAgent(String baseUrl, boolean headed, double slowMoMillis) {
    this.baseUrl = baseUrl.replaceAll("/+$", "");
    this.playwright = Playwright.create();
    BrowserType.LaunchOptions options =
        new BrowserType.LaunchOptions().setHeadless(!headed).setSlowMo(slowMoMillis);
    String channel = System.getenv().getOrDefault("ESPOFLOW_BROWSER_CHANNEL", "chrome");
    if (!channel.isBlank() && !channel.equals("bundled")) {
      options.setChannel(channel);
    }
    this.browser = playwright.chromium().launch(options);
    this.page = browser.newPage(new Browser.NewPageOptions().setViewportSize(1400, 900));
    this.page.setDefaultTimeout(30_000);
  }

  /** Opens the site and logs in if the login form is shown. */
  public void login(String username, String password) {
    page.navigate(baseUrl + "/");
    Locator loginButton = page.locator("#btn-login");
    Locator appShell = page.locator("#header a[href='#Contact'], #header a.navbar-brand");
    loginButton.or(appShell).first().waitFor();
    // The site may redirect (the public demo moves to a regional server), so keep the real one.
    java.net.URI landed = java.net.URI.create(page.url());
    baseUrl =
        landed.getScheme() + "://" + landed.getAuthority() + landed.getPath().replaceAll("/+$", "");
    if (!loginButton.isVisible()) {
      return; // Already logged in, as on the public demo.
    }
    if (username != null && !username.isBlank()) {
      page.fill("#field-userName", username);
    }
    if (password != null) {
      page.fill("#field-password", password);
    }
    loginButton.click();
    loginButton.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.DETACHED));
  }

  /**
   * Fills in and saves the Contact form, then returns the new record.
   *
   * @param allowDuplicates if EspoCRM warns about a possible duplicate, create it anyway
   */
  public CreatedRecord createContact(CreateContactCommand command, boolean allowDuplicates) {
    page.navigate(baseUrl + "/#Contact/create");
    Locator form = page.locator(".record .edit, .record");
    form.first().waitFor();

    Locator lastName = page.locator(".record input[data-name='lastName']");
    lastName.waitFor();
    if (!command.firstName().isEmpty()) {
      page.locator(".record input[data-name='firstName']").fill(command.firstName());
    }
    lastName.fill(command.lastName());
    if (!command.email().isEmpty()) {
      page.locator(".record input.email-address").first().fill(command.email());
    }
    if (!command.phone().isEmpty()) {
      page.locator(".record .field[data-name='phoneNumber'] input.phone-number")
          .first()
          .fill(command.phone());
    }

    page.locator(".record button[data-action='save']").first().click();

    // EspoCRM either opens the new record or asks about a possible duplicate.
    Locator duplicateDialog = page.locator(".modal-dialog button[data-name='save']");
    Locator savedTitle = page.locator(".page-header .header-title .title");
    Locator validationError = page.locator(".record .popover, .alert-danger");
    duplicateDialog.or(savedTitle).or(validationError).first().waitFor();
    if (validationError.first().isVisible() && !savedTitle.isVisible()) {
      page.waitForTimeout(500); // the field's own message appears just after the alert
      Locator message = page.locator(".popover");
      String text =
          message.count() > 0
              ? message.first().innerText().strip()
              : validationError.first().innerText().strip();
      throw new ValidationException(text);
    }
    if (duplicateDialog.isVisible()) {
      if (!allowDuplicates) {
        page.locator(".modal-dialog button[data-name='cancel']").click();
        throw new DuplicateException();
      }
      duplicateDialog.click();
    }
    page.waitForURL(RECORD_URL);
    savedTitle.waitFor();

    String url = page.url();
    String id = RECORD_URL.matcher(url).replaceFirst("$1");
    return new CreatedRecord(id, url, savedTitle.innerText().strip());
  }

  /** Saves a screenshot of the current page, useful as proof in a demo. */
  public void screenshot(java.nio.file.Path path) {
    page.screenshot(new Page.ScreenshotOptions().setPath(path).setFullPage(false));
  }

  @Override
  public void close() {
    browser.close();
    playwright.close();
  }
}
