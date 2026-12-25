/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.dolphinscheduler.e2e.pages.datasource;

import org.apache.dolphinscheduler.e2e.core.UiInteraction;
import org.apache.dolphinscheduler.e2e.core.WebDriverWaitFactory;
import org.apache.dolphinscheduler.e2e.pages.common.NavBarPage;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import lombok.Getter;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.Keys;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.remote.RemoteWebDriver;
import org.openqa.selenium.support.FindBy;
import org.openqa.selenium.support.FindBys;
import org.openqa.selenium.support.PageFactory;
import org.openqa.selenium.support.ui.ExpectedConditions;

@Getter
public class DataSourcePage extends NavBarPage implements NavBarPage.NavBarItem {

    @FindBy(className = "btn-create-data-source")
    private WebElement buttonCreateDataSource;

    @FindBy(className = "data-source-items")
    private List<WebElement> dataSourceItemsList;

    @FindBys({
            @FindBy(className = "n-popconfirm__action"),
            @FindBy(className = "n-button--primary-type"),
    })
    private WebElement buttonConfirm;

    @FindBy(className = "dialog-source-modal")
    private WebElement dataSourceModal;

    private final CreateDataSourceForm createDataSourceForm;

    public DataSourcePage(RemoteWebDriver driver) {
        super(driver);

        createDataSourceForm = new CreateDataSourceForm();
    }

    public DataSourcePage createDataSource(String dataSourceType, String dataSourceName, String dataSourceDescription,
                                           String ip, String port, String userName, String password, String database,
                                           String jdbcParams) {
        UiInteraction.click(driver, ".btn-create-data-source");

        WebDriverWaitFactory.createWebDriverWait(driver).until(ExpectedConditions.visibilityOf(dataSourceModal));
        String typeLabel = dataSourceType.toUpperCase(Locale.ROOT);
        // Labels such as HIVE/IMPALA are class tokens, but not valid unescaped CSS identifiers.
        String typeClass = typeLabel.replace("\\", "\\\\").replace("'", "\\'") + "-box";
        UiInteraction.click(driver, ".dialog-source-modal [class~='" + typeClass + "']");

        WebDriverWaitFactory.createWebDriverWait(driver).until(ExpectedConditions.textToBePresentInElementLocated(
                By.className("dialog-create-data-source"), typeLabel));

        createDataSourceForm().inputDataSourceName().sendKeys(dataSourceName);
        createDataSourceForm().inputDataSourceDescription().sendKeys(dataSourceDescription);
        createDataSourceForm().inputIP().sendKeys(ip);
        createDataSourceForm().inputPort().sendKeys(Keys.CONTROL + "a");
        createDataSourceForm().inputPort().sendKeys(Keys.BACK_SPACE);
        createDataSourceForm().inputPort().sendKeys(port);
        createDataSourceForm().inputUserName().sendKeys(userName);
        createDataSourceForm().inputPassword().sendKeys(password);
        if (createDataSourceForm().inputDataBase().isDisplayed()) {
            createDataSourceForm().inputDataBase().sendKeys(database);
        }

        if (!"".equals(jdbcParams)) {
            createDataSourceForm().inputJdbcParams().sendKeys(jdbcParams);
        }

        UiInteraction.click(driver, ".dialog-create-data-source .btn-submit");
        WebDriverWaitFactory.createWebDriverWait(driver).until(ExpectedConditions.invisibilityOfElementLocated(
                By.cssSelector(".dialog-create-data-source")));

        return this;
    }

    public DataSourcePage editDataSource(String name) {
        dataSourceItemsList()
                .stream()
                .filter(it -> it.getText().contains(name))
                .flatMap(it -> it.findElements(By.className("btn-edit")).stream())
                .filter(WebElement::isDisplayed)
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No edit button in data source list"))
                .click();

        WebDriverWaitFactory.createWebDriverWait(driver).until(ExpectedConditions.visibilityOfElementLocated(
                By.className("dialog-create-data-source")));

        return this;
    }

    public DataSourcePage testConnection() {
        // The edit form echoes the password masked by the query APIs, and the click is dropped by
        // form validation until the async queryById has filled the form.
        waitForMaskedPassword();
        clickTestConnection();
        WebDriverWaitFactory.createWebDriverWait(driver, Duration.ofSeconds(30)).until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".n-message--success-type")));

        return this;
    }

    public DataSourcePage testConnectionExpectingFailure() {
        // Call it once the form is ready (after testConnection()'s implicit wait or inputPassword()).
        clickTestConnection();
        WebDriverWaitFactory.createWebDriverWait(driver, Duration.ofSeconds(30)).until(
                ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".n-message--error-type")));

        return this;
    }

    public DataSourcePage inputPassword(String password) {
        waitForMaskedPassword();
        final WebElement input =
                driver.findElement(By.cssSelector(".dialog-create-data-source .input-password input"));
        input.sendKeys(Keys.CONTROL + "a");
        input.sendKeys(Keys.BACK_SPACE);
        input.sendKeys(password);

        return this;
    }

    private void waitForMaskedPassword() {
        WebDriverWaitFactory.createWebDriverWait(driver)
                .until(ExpectedConditions.textToBePresentInElementValue(
                        By.cssSelector(".dialog-create-data-source .input-password input"), "******"));
    }

    private void clickTestConnection() {
        // A message stays visible for a while after it is shown, so a success notification left over
        // from an earlier connection test would satisfy the wait that follows this click even if the
        // current request failed. Wait for previous notifications to disappear before clicking.
        WebDriverWaitFactory.createWebDriverWait(driver).until(webDriver -> webDriver
                .findElements(By.cssSelector(".n-message"))
                .stream()
                .noneMatch(WebElement::isDisplayed));
        UiInteraction.click(driver, ".dialog-create-data-source .btn-test-connection");
    }

    public DataSourcePage submit() {
        UiInteraction.click(driver, ".dialog-create-data-source .btn-submit");
        WebDriverWaitFactory.createWebDriverWait(driver).until(ExpectedConditions.invisibilityOfElementLocated(
                By.cssSelector(".dialog-create-data-source")));

        return this;
    }

    public DataSourcePage cancel() {
        UiInteraction.click(driver, ".dialog-create-data-source .btn-cancel");
        WebDriverWaitFactory.createWebDriverWait(driver).until(ExpectedConditions.invisibilityOfElementLocated(
                By.cssSelector(".dialog-create-data-source")));

        return this;
    }

    public DataSourcePage delete(String name) {
        dataSourceItemsList()
                .stream()
                .filter(it -> it.getText().contains(name))
                .flatMap(it -> it.findElements(By.className("btn-delete")).stream())
                .filter(WebElement::isDisplayed)
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No delete button in data source list"))
                .click();

        ((JavascriptExecutor) driver).executeScript("arguments[0].click();", buttonConfirm());

        return this;
    }

    @Getter
    public class CreateDataSourceForm {

        CreateDataSourceForm() {
            PageFactory.initElements(driver, this);
        }

        @FindBy(className = "n-base-select-option__content")
        private List<WebElement> selectDataSourceType;

        @FindBys({
                @FindBy(className = "btn-data-source-type-drop-down"),
                @FindBy(className = "n-base-selection"),
        })
        private WebElement btnDataSourceTypeDropdown;

        @FindBys({
                @FindBy(className = "input-data-source-name"),
                @FindBy(tagName = "input"),
        })
        private WebElement inputDataSourceName;

        @FindBys({
                @FindBy(className = "input-data-source-description"),
                @FindBy(tagName = "textarea"),
        })
        private WebElement inputDataSourceDescription;

        @FindBys({
                @FindBy(className = "input-ip"),
                @FindBy(tagName = "input"),
        })
        private WebElement inputIP;

        @FindBys({
                @FindBy(className = "input-port"),
                @FindBy(tagName = "input"),
        })
        private WebElement inputPort;

        @FindBys({
                @FindBy(className = "input-username"),
                @FindBy(tagName = "input"),
        })
        private WebElement inputUserName;

        @FindBys({
                @FindBy(className = "input-password"),
                @FindBy(tagName = "input"),
        })
        private WebElement inputPassword;

        @FindBys({
                @FindBy(className = "input-data-base"),
                @FindBy(tagName = "input"),
        })
        private WebElement inputDataBase;

        @FindBys({
                @FindBy(className = "input-jdbc-params"),
                @FindBy(tagName = "textarea"),
        })
        private WebElement inputJdbcParams;

        @FindBy(className = "btn-submit")
        private WebElement buttonSubmit;

        @FindBy(className = "btn-cancel")
        private WebElement buttonCancel;

        @FindBy(className = "btn-test-connection")
        private WebElement btnTestConnection;

        @FindBys({
                @FindBy(className = "input-zeppelin_rest_endpoint"),
                @FindBy(tagName = "input"),
        })
        private WebElement inputZeppelinRestEndpoint;

        @FindBys({
                @FindBy(className = "input-kubeConfig"),
                @FindBy(tagName = "textarea"),
        })
        private WebElement inputKubeConfig;

    }
}
