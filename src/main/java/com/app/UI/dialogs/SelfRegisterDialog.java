package com.app.UI.dialogs;

import com.app.Controllers.AuthController;
import com.app.Utils.ValidationUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * Diálogo de auto-registro desde el inicio de sesión.
 * Permite crear una nueva cuenta con rol estándar {@code Empleado}.
 */
public class SelfRegisterDialog extends BaseDialog {

    private StyledField txtFirstName;
    private StyledField txtLastName;
    private StyledField txtEmail;
    private StyledPasswordField txtPassword;
    private StyledPasswordField txtConfirmPassword;
    private JButton btnRegister;

    private String registeredEmail = "";
    private final AuthController authController = new AuthController();

    public SelfRegisterDialog(Window parent) {
        super(parent, "Crear Cuenta", "👤");
        setSize(480, 560);
        setLocationRelativeTo(parent);

        setContentBody(buildBody());
        setFooter(buildFooter());
    }

    private JPanel buildBody() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Color.WHITE);
        form.setBorder(new EmptyBorder(20, 28, 14, 28));

        GridBagConstraints gc = new GridBagConstraints();
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        int row = 0;

        // Nombre
        gc.gridx = 0; gc.gridy = row; gc.gridwidth = 1; gc.insets = ins(0, 0, 4, 8);
        form.add(fieldLabel("Nombre *"), gc);
        gc.gridx = 1; gc.insets = ins(0, 8, 4, 0);
        form.add(fieldLabel("Apellido *"), gc);
        row++;

        txtFirstName = styledField("Ej. María");
        txtLastName = styledField("Ej. Gómez");
        gc.gridx = 0; gc.gridy = row; gc.insets = ins(0, 0, 14, 8);
        form.add(txtFirstName, gc);
        gc.gridx = 1; gc.insets = ins(0, 8, 14, 0);
        form.add(txtLastName, gc);
        row++;

        // Correo
        gc.gridx = 0; gc.gridy = row; gc.gridwidth = 2; gc.insets = ins(0, 0, 4, 0);
        form.add(fieldLabel("Correo Electrónico *"), gc);
        row++;

        txtEmail = styledField("usuario@compraventa.com");
        gc.gridy = row; gc.insets = ins(0, 0, 14, 0);
        form.add(txtEmail, gc);
        row++;

        // Contraseña
        gc.gridy = row; gc.insets = ins(0, 0, 4, 0);
        form.add(fieldLabel("Contraseña * (mín. 6 caracteres)"), gc);
        row++;

        txtPassword = styledPasswordField("Ingresa una contraseña segura");
        gc.gridy = row; gc.insets = ins(0, 0, 14, 0);
        form.add(txtPassword, gc);
        row++;

        // Confirmar contraseña
        gc.gridy = row; gc.insets = ins(0, 0, 4, 0);
        form.add(fieldLabel("Confirmar Contraseña *"), gc);
        row++;

        txtConfirmPassword = styledPasswordField("Repite la contraseña");
        gc.gridy = row; gc.insets = ins(0, 0, 8, 0);
        form.add(txtConfirmPassword, gc);
        row++;

        JLabel lblNote = new JLabel("Las cuentas nuevas se crean con rol Empleado.");
        lblNote.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        lblNote.setForeground(TEXT_MUTED);
        gc.gridy = row; gc.insets = ins(4, 0, 0, 0);
        form.add(lblNote, gc);

        return form;
    }

    private JPanel buildFooter() {
        JButton btnCancel = buildCancelButton();
        btnRegister = buildSuccessButton("Crear Cuenta");
        btnCancel.addActionListener(e -> onCancel());
        btnRegister.addActionListener(e -> doRegister());
        return buildStandardFooter(btnCancel, btnRegister);
    }

    private void doRegister() {
        String firstName = txtFirstName.getText().trim();
        String lastName = txtLastName.getText().trim();
        String email = txtEmail.getText().trim();
        String password = new String(txtPassword.getPassword());
        String confirm = new String(txtConfirmPassword.getPassword());

        if (firstName.isBlank()) {
            showValidationError("El nombre es obligatorio.");
            return;
        }
        if (lastName.isBlank()) {
            showValidationError("El apellido es obligatorio.");
            return;
        }
        if (!ValidationUtils.isValidEmail(email)) {
            showValidationError("Ingresa un correo electrónico válido.");
            return;
        }
        if (password.length() < 6) {
            showValidationError("La contraseña debe tener al menos 6 caracteres.");
            return;
        }
        if (!password.equals(confirm)) {
            showValidationError("Las contraseñas no coinciden.");
            return;
        }

        btnRegister.setEnabled(false);
        btnRegister.setText("Registrando...");

        authController.registerSelf(firstName, lastName, email, password, confirm, this,
                () -> {
                    registeredEmail = email.toLowerCase();
                    confirmed = true;
                    dispose();
                },
                (msg, ex) -> {
                    showValidationError(msg);
                    btnRegister.setEnabled(true);
                    btnRegister.setText("Crear Cuenta");
                }
        );
    }

    public String getRegisteredEmail() {
        return registeredEmail;
    }
}
