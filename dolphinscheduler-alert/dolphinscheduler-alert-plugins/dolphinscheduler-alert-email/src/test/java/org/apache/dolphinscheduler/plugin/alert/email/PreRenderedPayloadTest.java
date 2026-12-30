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

package org.apache.dolphinscheduler.plugin.alert.email;

import org.apache.dolphinscheduler.alert.api.AlertConstants;
import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.alert.api.ShowType;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.spi.params.PluginParamsTransfer;

import org.apache.commons.mail.HtmlEmail;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;

import javax.mail.Message;
import javax.mail.Multipart;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeUtility;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class PreRenderedPayloadTest {

    @TempDir
    Path directory;

    @Test
    void renderedAttachmentModesSendRealMimeWithReadableXlsxAndCorrectBody() throws Exception {
        for (ShowType type : new ShowType[]{ShowType.ATTACHMENT, ShowType.TABLE_ATTACHMENT}) {
            for (AlertFormatType format : new AlertFormatType[]{AlertFormatType.HTML, AlertFormatType.TEXT}) {
                for (boolean sql : new boolean[]{true, false}) {
                    Map<String, String> params =
                            PluginParamsTransfer.getPluginParamsMap(new EmailAlertChannelTest().getEmailAlertParams());
                    params.put(AlertConstants.NAME_SHOW_TYPE, type.getDescp());
                    params.put(EmailConstants.XLS_FILE_PATH, directory.toString());
                    AlertData data = AlertData.builder().preRendered(true).renderedTitle("Revenue \"A&B\" \\test")
                            .renderedContent("<b>Rendered body</b>").formatType(format)
                            .legacyContent("[{\"fallback\":\"legacy\"}]")
                            .rawContext(sql ? Collections.singletonMap("taskResult", "[{\"result\":\"SQL value\"}]")
                                    : Collections.emptyMap())
                            .build();
                    try (MockedStatic<Transport> transport = Mockito.mockStatic(Transport.class)) {
                        transport.when(() -> Transport.send(Mockito.any(Message.class))).thenAnswer(call -> {
                            MimeMessage message = call.getArgument(0);
                            message.saveChanges();
                            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                            message.writeTo(bytes);
                            MimeMessage captured = new MimeMessage(Session.getInstance(new Properties()),
                                    new ByteArrayInputStream(bytes.toByteArray()));
                            Assertions.assertEquals(data.getRenderedTitle(), captured.getSubject());
                            Multipart parts = (Multipart) captured.getContent();
                            Assertions.assertEquals(2, parts.getCount());
                            Assertions.assertTrue(parts.getBodyPart(0)
                                    .isMimeType(format == AlertFormatType.HTML ? "text/html" : "text/plain"));
                            String body = (String) parts.getBodyPart(0).getContent();
                            Assertions.assertTrue(body.contains(
                                    type == ShowType.ATTACHMENT ? "Please see the attachment"
                                            : data.getRenderedContent()));
                            if (type == ShowType.ATTACHMENT && format == AlertFormatType.HTML) {
                                Assertions.assertTrue(body.contains("Revenue &quot;A&amp;B&quot; \\test"));
                            }
                            Assertions.assertEquals(data.getRenderedTitle() + ".xlsx",
                                    MimeUtility.decodeText(parts.getBodyPart(1).getFileName()));
                            try (XSSFWorkbook workbook = new XSSFWorkbook(parts.getBodyPart(1).getInputStream())) {
                                Assertions.assertEquals(sql ? "result" : "fallback",
                                        workbook.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
                                Assertions.assertEquals(sql ? "SQL value" : "legacy",
                                        workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
                            }
                            return null;
                        });
                        Assertions.assertTrue(new MailSender(params).sendMails(data).isSuccess());
                        transport.verify(() -> Transport.send(Mockito.any(Message.class)));
                    }
                }
            }
        }
    }

    @Test
    void renderedEmailUsesHtmlOrPlainTextWithoutBuildingLegacyTables() throws Exception {
        Map<String, String> params =
                PluginParamsTransfer.getPluginParamsMap(new EmailAlertChannelTest().getEmailAlertParams());
        for (ShowType type : new ShowType[]{ShowType.TABLE, ShowType.TEXT}) {
            params.put(AlertConstants.NAME_SHOW_TYPE, type.getDescp());
            for (AlertFormatType format : AlertFormatType.values()) {
                try (MockedConstruction<HtmlEmail> construction = Mockito.mockConstruction(HtmlEmail.class)) {
                    AlertData data = AlertData.builder().preRendered(true).renderedTitle("Rendered subject")
                            .renderedContent("<b>Rendered</b>").formatType(format).build();
                    Assertions.assertTrue(new MailSender(params).sendMails(data).isSuccess());
                    HtmlEmail email = construction.constructed().get(0);
                    Mockito.verify(email).setSubject("Rendered subject");
                    if (format == AlertFormatType.HTML) {
                        Mockito.verify(email).setHtmlMsg("<b>Rendered</b>");
                    } else {
                        Mockito.verify(email).setTextMsg("<b>Rendered</b>");
                    }
                    Mockito.verify(email).send();
                }
            }
        }
    }

    @Test
    void legacyEmailStillUsesTheConfiguredTableFormatter() throws Exception {
        Map<String, String> params =
                PluginParamsTransfer.getPluginParamsMap(new EmailAlertChannelTest().getEmailAlertParams());
        try (MockedConstruction<HtmlEmail> construction = Mockito.mockConstruction(HtmlEmail.class)) {
            AlertData data = new AlertData(1, "Legacy", "[{\"key\":\"value\"}]", null, 0);
            Assertions.assertTrue(new MailSender(params).sendMails(data).isSuccess());
            Mockito.verify(construction.constructed().get(0)).setMsg(Mockito.contains("value"));
        }
    }
}
