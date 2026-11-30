package com.example.Pointage_Cleanic.services;


import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    /**
     * Expéditeur des messages : le compte SMTP configuré ({@code spring.mail.username}, variable
     * {@code MAIL_USERNAME}). Plus de repli sur une adresse écrite dans le code (lot 1 / 1c, D16) :
     * non renseigné, l'expéditeur n'est pas posé et le serveur SMTP applique le sien.
     */
    @Value("${spring.mail.username:}")
    private String expediteur = "";

    public void sendSimpleEmail(String to, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        if (aUnExpediteur()) {
            message.setFrom(expediteur);
        }
        mailSender.send(message);
    }

    public void sendHtmlEmail(String to, String subject, String html) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, "utf-8");

        helper.setText(html, true); // true = interpréter comme HTML
        helper.setTo(to);
        helper.setSubject(subject);
        if (aUnExpediteur()) {
            helper.setFrom(expediteur);
        }

        mailSender.send(message);
    }


    private boolean aUnExpediteur() {
        return expediteur != null && !expediteur.isBlank();
    }
}
