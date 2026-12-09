package com.app;

import com.app.Infrastructure.DataBase.ConnectionPool;
import com.app.Infrastructure.logging.LoggerFactory;
import com.app.UI.Frame.LoginFrame;
import org.slf4j.Logger;
import javax.swing.*;

public class App {

    private static final Logger log = LoggerFactory.getLogger(App.class);

    public static void main(String[] args) {
        Runtime.getRuntime().addShutdownHook(new Thread(ConnectionPool::close, "compraventa-pool-shutdown"));

        SwingUtilities.invokeLater(() -> {
            try {
                com.formdev.flatlaf.FlatLightLaf.setup();
            } catch (Exception e) {
                try {
                    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                } catch (Exception ex) {
                    log.warn("No se pudo cargar el LookAndFeel del sistema, usando el por defecto.", ex);
                }
            }
            new LoginFrame().setVisible(true);
        });
    }
}
