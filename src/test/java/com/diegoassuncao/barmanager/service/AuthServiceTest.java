package com.diegoassuncao.barmanager.service;

import com.diegoassuncao.barmanager.infrastructure.entity.Role;
import com.diegoassuncao.barmanager.infrastructure.entity.Usuario;
import com.diegoassuncao.barmanager.infrastructure.security.JwtService;
import com.diegoassuncao.barmanager.web.dto.LoginRequestDTO;
import com.diegoassuncao.barmanager.web.dto.LoginResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private AuthenticationManager authenticationManager;

    @InjectMocks
    private AuthService authService;

    @Test
    @DisplayName("login: credenciais válidas retornam token e dados do usuário")
    void login_comCredenciaisValidas_retornaTokenEDadosDoUsuario() {
        LoginRequestDTO request = new LoginRequestDTO();
        request.setNomeUsuario("maria-silva25");
        request.setSenha("Senha@123");

        Usuario usuario = Usuario.builder()
                .nomeCompleto("Maria Silva")
                .perfil(Role.CAIXA)
                .build();

        Authentication autenticacao = mock(Authentication.class);
        when(autenticacao.getPrincipal()).thenReturn(usuario);
        when(authenticationManager.authenticate(any(Authentication.class))).thenReturn(autenticacao);
        when(jwtService.gerarToken(usuario)).thenReturn("token-falso");

        LoginResponseDTO resposta = authService.login(request);

        assertThat(resposta)
                .usingRecursiveComparison()
                .isEqualTo(new LoginResponseDTO("Maria Silva", Role.CAIXA, "token-falso"));
    }

    @Test
    @DisplayName("login: credenciais inválidas propagam a exceção e NÃO geram token")
    void login_comCredenciaisInvalidas_propagaExcecaoENaoGeraToken() {
        LoginRequestDTO request = new LoginRequestDTO();
        request.setNomeUsuario("maria-silva25");
        request.setSenha("senha-errada");

        when(authenticationManager.authenticate(any(Authentication.class)))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BadCredentialsException.class);

        verifyNoInteractions(jwtService);
    }
}