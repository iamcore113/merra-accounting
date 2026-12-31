package org.merra.services;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Currency;
import java.util.Locale;

import org.merra.entities.Invoice;
import org.merra.entities.Organization;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/**
 * Dispatches branded HTML transactional emails for membership events and invoice reminders.
 */
@Service
public class NotificationEmailService {

    private static final Logger logger = LoggerFactory.getLogger(NotificationEmailService.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("MMMM d, yyyy");

    @Value("${spring.mail.username:noreply@merra.example}")
    private String emailFrom = "noreply@merra.example";

    @Value("${app.frontend.url:http://localhost:4200}")
    private String frontendUrl = "http://localhost:4200";

    private final JavaMailSender mailSender;

    @Autowired
    public NotificationEmailService(@Autowired(required = false) JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public boolean sendMemberRemovedEmail(String toEmail, String organizationDisplayName) {
        if (toEmail == null || toEmail.isBlank()) {
            return false;
        }
        String safeOrg = escape(organizationDisplayName != null && !organizationDisplayName.isBlank()
                ? organizationDisplayName.trim()
                : "your organization");
        String subject = "You were removed from " + (organizationDisplayName != null ? organizationDisplayName.trim() : "an organization") + " on MERRA";
        String body = """
                <h2 style="margin:0 0 12px 0;color:#1e293b;font-size:20px;font-weight:600;">Organization Membership Removed</h2>
                <p style="margin:0 0 18px 0;color:#475569;font-size:15px;line-height:1.6;">
                  Your membership with <strong style="color:#1e293b;">%s</strong> has been removed by an organization administrator.
                </p>
                <p style="margin:0 0 22px 0;color:#475569;font-size:14px;line-height:1.6;">
                  You will no longer be able to access that organization's accounting workspace. If you believe this was done in error, please contact an administrator of %s.
                </p>
                <div style="text-align:center;margin:24px 0 8px 0;">
                  <a href="%s" style="display:inline-block;background:#689d4b;color:#ffffff;text-decoration:none;font-weight:600;font-size:14px;padding:11px 24px;border:1px solid #689d4b;">
                    Open MERRA
                  </a>
                </div>
                """.formatted(safeOrg, safeOrg, escape(frontendUrl));
        return sendHtmlEmail(toEmail.trim(), subject, body);
    }

    public boolean sendMemberRoleChangedEmail(
            String toEmail,
            String organizationDisplayName,
            String oldRole,
            String newRole) {
        if (toEmail == null || toEmail.isBlank()) {
            return false;
        }
        String orgName = (organizationDisplayName != null && !organizationDisplayName.isBlank())
                ? organizationDisplayName.trim()
                : "your organization";
        String subject = "Your role in " + orgName + " has been updated on MERRA";
        String body = """
                <h2 style="margin:0 0 12px 0;color:#1e293b;font-size:20px;font-weight:600;">Membership Role Updated</h2>
                <p style="margin:0 0 18px 0;color:#475569;font-size:15px;line-height:1.6;">
                  An administrator has updated your membership role in <strong style="color:#1e293b;">%s</strong>.
                </p>
                <table role="presentation" style="width:100%%;border-collapse:collapse;border:1px solid #e2e8f0;margin:0 0 24px 0;font-size:14px;">
                  <tr>
                    <td style="padding:10px 14px;background:#f4f8f1;color:#64748b;font-weight:500;width:40%%;border-bottom:1px solid #e2e8f0;">Organization</td>
                    <td style="padding:10px 14px;color:#1e293b;font-weight:600;border-bottom:1px solid #e2e8f0;">%s</td>
                  </tr>
                  <tr>
                    <td style="padding:10px 14px;background:#f4f8f1;color:#64748b;font-weight:500;border-bottom:1px solid #e2e8f0;">Previous Role</td>
                    <td style="padding:10px 14px;color:#475569;border-bottom:1px solid #e2e8f0;">%s</td>
                  </tr>
                  <tr>
                    <td style="padding:10px 14px;background:#f4f8f1;color:#64748b;font-weight:500;">New Role</td>
                    <td style="padding:10px 14px;color:#1e293b;font-weight:600;">%s</td>
                  </tr>
                </table>
                <div style="text-align:center;margin:24px 0 8px 0;">
                  <a href="%s" style="display:inline-block;background:#689d4b;color:#ffffff;text-decoration:none;font-weight:600;font-size:14px;padding:11px 24px;border:1px solid #689d4b;">
                    Open MERRA
                  </a>
                </div>
                """.formatted(
                escape(orgName),
                escape(orgName),
                escape(oldRole != null ? oldRole : "N/A"),
                escape(newRole != null ? newRole : "N/A"),
                escape(frontendUrl));
        return sendHtmlEmail(toEmail.trim(), subject, body);
    }

    public boolean sendInvoiceReminderEmail(
            String toEmail,
            String customerName,
            Organization org,
            Invoice invoice,
            long daysUntilDue) {
        if (toEmail == null || toEmail.isBlank() || org == null || invoice == null) {
            return false;
        }
        String orgName = org.getDisplayName() != null ? org.getDisplayName() : "MERRA Business";
        String invoiceNum = invoice.getInvoiceNumber() != null ? invoice.getInvoiceNumber() : "Invoice";
        String dueWindowText = daysUntilDue == 0
                ? "is due <strong style=\"color:#1e293b;\">today</strong>"
                : "is due in <strong style=\"color:#1e293b;\">" + daysUntilDue + (daysUntilDue == 1 ? " day" : " days") + "</strong>";
        String formattedDueDate = invoice.getDueDate() != null ? invoice.getDueDate().format(DATE_FORMATTER) : "N/A";
        String formattedTotal = formatAmount(invoice.getGrandTotal(), org.getDefaultCurrency());
        String recipientGreeting = (customerName != null && !customerName.isBlank())
                ? "Hello " + escape(customerName.trim()) + ","
                : "Hello,";

        String subject = "Payment Reminder: Invoice " + invoiceNum + " from " + orgName;
        String body = """
                <h2 style="margin:0 0 12px 0;color:#1e293b;font-size:20px;font-weight:600;">Invoice Payment Reminder</h2>
                <p style="margin:0 0 18px 0;color:#475569;font-size:15px;line-height:1.6;">
                  %s<br/>
                  This is a friendly reminder that your outstanding invoice <strong style="color:#1e293b;">%s</strong> from <strong style="color:#1e293b;">%s</strong> %s.
                </p>
                <table role="presentation" style="width:100%%;border-collapse:collapse;border:1px solid #e2e8f0;margin:0 0 24px 0;font-size:14px;">
                  <tr>
                    <td style="padding:10px 14px;background:#f4f8f1;color:#64748b;font-weight:500;width:42%%;border-bottom:1px solid #e2e8f0;">Invoice Number</td>
                    <td style="padding:10px 14px;color:#1e293b;font-weight:600;border-bottom:1px solid #e2e8f0;">%s</td>
                  </tr>
                  <tr>
                    <td style="padding:10px 14px;background:#f4f8f1;color:#64748b;font-weight:500;border-bottom:1px solid #e2e8f0;">Amount Due</td>
                    <td style="padding:10px 14px;color:#1e293b;font-weight:600;border-bottom:1px solid #e2e8f0;">%s</td>
                  </tr>
                  <tr>
                    <td style="padding:10px 14px;background:#f4f8f1;color:#64748b;font-weight:500;border-bottom:1px solid #e2e8f0;">Due Date</td>
                    <td style="padding:10px 14px;color:#1e293b;font-weight:600;border-bottom:1px solid #e2e8f0;">%s</td>
                  </tr>
                  <tr>
                    <td style="padding:10px 14px;background:#f4f8f1;color:#64748b;font-weight:500;">Status</td>
                    <td style="padding:10px 14px;color:#1e293b;font-weight:600;">%s</td>
                  </tr>
                </table>
                <p style="margin:0;color:#64748b;font-size:13px;line-height:1.6;">
                  If you have already made this payment, please disregard this reminder or reply to %s.
                </p>
                """.formatted(
                recipientGreeting,
                escape(invoiceNum),
                escape(orgName),
                dueWindowText,
                escape(invoiceNum),
                escape(formattedTotal),
                escape(formattedDueDate),
                escape(invoice.getStatus()),
                escape(org.getEmail() != null ? org.getEmail() : orgName));

        return sendHtmlEmail(toEmail.trim(), subject, body);
    }

    private boolean sendHtmlEmail(String toEmail, String subject, String innerHtml) {
        if (mailSender == null) {
            logger.warn("JavaMailSender is not configured; skipping email '{}' to {}", subject, toEmail);
            return false;
        }
        try {
            String html = """
                    <div style="font-family:Inter,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;background:#f8fafc;padding:32px 16px;">
                      <div style="max-width:600px;margin:0 auto;background:#ffffff;border:1px solid #e2e8f0;">
                        <div style="background:#689d4b;padding:24px 32px;">
                          <div style="color:#ffffff;font-size:22px;font-weight:700;letter-spacing:1px;">MERRA</div>
                          <div style="color:#f4f8f1;font-size:13px;margin-top:4px;">Accounting Platform</div>
                        </div>
                        <div style="padding:32px;">
                          %s
                        </div>
                        <div style="padding:16px 32px;background:#f8fafc;border-top:1px solid #e2e8f0;color:#94a3b8;font-size:12px;text-align:center;">
                          This is an automated message from MERRA. Please do not reply directly to this notification.
                        </div>
                      </div>
                    </div>
                    """.formatted(innerHtml);

            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true);
            helper.setTo(toEmail);
            helper.setFrom(emailFrom);
            helper.setSubject(subject);
            helper.setText(html, true);
            mailSender.send(mimeMessage);
            return true;
        } catch (MessagingException | MailException e) {
            logger.error("Failed to send email '{}' to {}: {}", subject, toEmail, e.getMessage());
            return false;
        }
    }

    private String formatAmount(BigDecimal amount, String currencyCode) {
        if (amount == null) {
            return "N/A";
        }
        String code = (currencyCode != null && !currencyCode.isBlank()) ? currencyCode.trim().toUpperCase() : "USD";
        try {
            NumberFormat nf = NumberFormat.getCurrencyInstance(Locale.US);
            nf.setCurrency(Currency.getInstance(code));
            return nf.format(amount);
        } catch (Exception e) {
            return code + " " + amount.toPlainString();
        }
    }

    private String escape(String value) {
        return value != null ? HtmlUtils.htmlEscape(value) : "";
    }
}
