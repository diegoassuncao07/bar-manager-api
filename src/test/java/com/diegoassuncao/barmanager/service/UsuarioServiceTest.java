package com.diegoassuncao.barmanager.service;
import com.diegoassuncao.barmanager.web.dto.UsuarioListagemDTO;
import java.util.List;
import com.diegoassuncao.barmanager.exception.OperacaoNaoPermitidaException;
import com.diegoassuncao.barmanager.exception.RegistroDuplicadoException;
import com.diegoassuncao.barmanager.infrastructure.entity.Role;
import com.diegoassuncao.barmanager.infrastructure.entity.Usuario;
import com.diegoassuncao.barmanager.infrastructure.repository.UsuarioRepository;
import com.diegoassuncao.barmanager.web.dto.CadastroUsuarioDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UsuarioServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UsuarioService usuarioService;

    // criarUsuario

    @Test
    @DisplayName("criarUsuario: grava o HASH da senha, nunca a senha pura")
    void criarUsuario_comDadosValidos_salvaSenhaCodificada() {
        CadastroUsuarioDTO cadastro = criarCadastro();
        when(passwordEncoder.encode("Senha@123")).thenReturn("hash-falso");
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(invocacao -> invocacao.getArgument(0));

        usuarioService.criarUsuario(cadastro);

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).save(captor.capture());
        Usuario salvo = captor.getValue();
        assertThat(salvo.getSenha()).isEqualTo("hash-falso").isNotEqualTo("Senha@123");
        assertThat(salvo.getNomeUsuario()).startsWith("maria-silva");
        assertThat(salvo.getPerfil()).isEqualTo(Role.CAIXA);
    }

    @Test
    @DisplayName("criarUsuario: e-mail já cadastrado lança RegistroDuplicadoException e não salva")
    void criarUsuario_comEmailDuplicado_lancaRegistroDuplicadoENaoSalva() {
        CadastroUsuarioDTO cadastro = criarCadastro();
        when(usuarioRepository.existsByEmailIgnoreCase("maria@barmanager.example")).thenReturn(true);

        assertThatThrownBy(() -> usuarioService.criarUsuario(cadastro))
                .isInstanceOf(RegistroDuplicadoException.class)
                .hasMessage("Este email já existe");

        verify(usuarioRepository, never()).save(any());
    }

    // desativarUsuario

    @Test
    @DisplayName("desativarUsuario: não permite desativar o próprio usuário")
    void desativarUsuario_proprioUsuario_lancaOperacaoNaoPermitida() {
        Usuario admin = Usuario.builder().id(2L).perfil(Role.ADMIN).build();
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> usuarioService.desativarUsuario(2L, 2L))
                .isInstanceOf(OperacaoNaoPermitidaException.class);

        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("desativarUsuario: não permite desativar o último ADMIN ativo")
    void desativarUsuario_ultimoAdminAtivo_lancaOperacaoNaoPermitida() {
        Usuario admin = Usuario.builder().id(2L).perfil(Role.ADMIN).build();
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(usuarioRepository.countByPerfilAndAtivoTrue(Role.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> usuarioService.desativarUsuario(2L, 1L))
                .isInstanceOf(OperacaoNaoPermitidaException.class);

        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("desativarUsuario: usuário já inativo não gera nova gravação (idempotente)")
    void desativarUsuario_usuarioJaInativo_naoSalva() {
        Usuario inativo = Usuario.builder().id(3L).perfil(Role.CAIXA).ativo(false).build();
        when(usuarioRepository.findById(3L)).thenReturn(Optional.of(inativo));

        usuarioService.desativarUsuario(3L, 1L);

        verify(usuarioRepository, never()).save(any());
    }

    @Test
    @DisplayName("desativarUsuario: desativa usuário comum e salva")
    void desativarUsuario_usuarioComum_marcaInativoESalva() {
        Usuario caixa = Usuario.builder().id(3L).perfil(Role.CAIXA).build();
        when(usuarioRepository.findById(3L)).thenReturn(Optional.of(caixa));

        usuarioService.desativarUsuario(3L, 1L);

        assertThat(caixa.isAtivo()).isFalse();
        verify(usuarioRepository).save(caixa);
    }

    // listarUsuarios (mascaram o documento)

    @Test
    @DisplayName("listarUsuarios: expõe só os 4 últimos dígitos do documento")
    void listarUsuarios_comDocumento_retornaDocumentoMascarado() {
        // Arrange: um usuário com CPF completo, devolvido pelo repository falso
        Usuario usuario = Usuario.builder()
                .id(1L)
                .nomeUsuario("maria-silva25")
                .nomeCompleto("Maria Silva")
                .email("maria@barmanager.example")
                .documento("12345678901")
                .perfil(Role.CAIXA)
                .build();
        when(usuarioRepository.findAllByAtivoOrderByIdAsc(true)).thenReturn(List.of(usuario));

        // Act: chama o método PÚBLICO
        List<UsuarioListagemDTO> resultado = usuarioService.listarUsuarios(true);

        // Assert: o documento saiu mascarado
        assertThat(resultado).hasSize(1);
        assertThat(resultado.get(0)).extracting("documento").isEqualTo("*******8901");
    }

    @Test
    @DisplayName("listarUsuarios: documento nulo não quebra e sai todo mascarado")
    void listarUsuarios_comDocumentoNulo_retornaTudoMascarado() {
        Usuario usuario = Usuario.builder()
                .id(2L)
                .nomeUsuario("joao-souza25")
                .nomeCompleto("João Souza")
                .email("joao@barmanager.example")
                .documento(null)
                .perfil(Role.VENDEDOR)
                .build();
        when(usuarioRepository.findAllByAtivoOrderByIdAsc(true)).thenReturn(List.of(usuario));

        List<UsuarioListagemDTO> resultado = usuarioService.listarUsuarios(true);

        assertThat(resultado.get(0)).extracting("documento").isEqualTo("*******");
    }

    // apoio

    private CadastroUsuarioDTO criarCadastro() {
        CadastroUsuarioDTO cadastro = new CadastroUsuarioDTO();
        cadastro.setNomeCompleto("Maria Silva");
        cadastro.setDocumento("12345678901");
        cadastro.setEmail("maria@barmanager.example");
        cadastro.setSenha("Senha@123");
        cadastro.setPerfil(Role.CAIXA);
        return cadastro;
    }
}
