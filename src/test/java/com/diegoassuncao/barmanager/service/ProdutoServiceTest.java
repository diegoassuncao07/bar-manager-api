package com.diegoassuncao.barmanager.service;

import com.diegoassuncao.barmanager.exception.NomeDuplicadoException;
import com.diegoassuncao.barmanager.exception.ResourceNotFoundException;
import com.diegoassuncao.barmanager.infrastructure.entity.Produto;
import com.diegoassuncao.barmanager.infrastructure.entity.Role;
import com.diegoassuncao.barmanager.infrastructure.repository.ProdutoRepository;
import com.diegoassuncao.barmanager.web.dto.ProdutoRequestDTO;
import com.diegoassuncao.barmanager.web.dto.ProdutoResponseDTO;
import com.diegoassuncao.barmanager.web.dto.ProdutoUpdateRequestDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProdutoServiceTest {

    private static final String MENSAGEM_NAO_ENCONTRADO = "Produto não encontrado";

    @Mock
    private ProdutoRepository produtoRepository;

    @InjectMocks
    private ProdutoService produtoService;

    // criar

    @Test
    @DisplayName("criar: com nome disponível, salva o produto como ativo")
    void criar_comNomeDisponivel_salvaProdutoAtivo() {
        // Arrange
        ProdutoRequestDTO request = new ProdutoRequestDTO();
        request.setNome("Cerveja Pilsen 600ml");
        request.setDescricao("Cerveja gelada");
        request.setCategoria("Bebidas");

        when(produtoRepository.findByNomeIgnoreCase("Cerveja Pilsen 600ml")).thenReturn(Optional.empty());
        when(produtoRepository.save(any(Produto.class))).thenAnswer(invocacao -> {
            Produto produtoSalvo = invocacao.getArgument(0);
            produtoSalvo.setId(1L);
            return produtoSalvo;
        });

        // Act
        ProdutoResponseDTO resposta = produtoService.criar(request);

        // Assert
        ArgumentCaptor<Produto> captor = ArgumentCaptor.forClass(Produto.class);
        verify(produtoRepository).save(captor.capture());
        assertThat(captor.getValue().getAtivo()).isTrue();
        assertThat(resposta)
                .extracting("id", "nome", "ativo")
                .containsExactly(1L, "Cerveja Pilsen 600ml", true);
    }

    @Test
    @DisplayName("criar: com nome já em uso, lança NomeDuplicadoException e não salva")
    void criar_comNomeJaEmUso_lancaNomeDuplicadoENaoSalva() {
        ProdutoRequestDTO request = new ProdutoRequestDTO();
        request.setNome("Cerveja Pilsen 600ml");
        when(produtoRepository.findByNomeIgnoreCase("Cerveja Pilsen 600ml"))
                .thenReturn(Optional.of(criarProduto(5L, "Cerveja Pilsen 600ml", true)));

        assertThatThrownBy(() -> produtoService.criar(request))
                .isInstanceOf(NomeDuplicadoException.class);

        verify(produtoRepository, never()).save(any());
    }

    // visibilidade (buscarPorId)

    @Test
    @DisplayName("buscarPorId: produto inativo para CAIXA responde 404")
    void buscarPorId_produtoInativoParaCaixa_lancaNaoEncontrado() {
        when(produtoRepository.findById(3L)).thenReturn(Optional.of(criarProduto(3L, "Whisky", false)));

        assertThatThrownBy(() -> produtoService.buscarPorId(3L, Role.CAIXA))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(MENSAGEM_NAO_ENCONTRADO);
    }

    @Test
    @DisplayName("buscarPorId: produto inexistente usa a MESMA mensagem do inativo (não vaza existência)")
    void buscarPorId_produtoInexistente_usaMesmaMensagemDoInativo() {
        when(produtoRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> produtoService.buscarPorId(99L, Role.CAIXA))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(MENSAGEM_NAO_ENCONTRADO);
    }

    @Test
    @DisplayName("buscarPorId: ADMIN consegue ver produto inativo")
    void buscarPorId_produtoInativoParaAdmin_retornaProduto() {
        when(produtoRepository.findById(3L)).thenReturn(Optional.of(criarProduto(3L, "Whisky", false)));

        ProdutoResponseDTO resposta = produtoService.buscarPorId(3L, Role.ADMIN);

        assertThat(resposta).extracting("id", "ativo").containsExactly(3L, false);
    }

    // listarTodos

    @Test
    @DisplayName("listarTodos: CAIXA pedindo inativos recebe só ativos (filtro forçado)")
    void listarTodos_caixaPedindoInativos_forcaFiltroDeAtivos() {
        Pageable pagina = PageRequest.of(0, 10);
        when(produtoRepository.findByAtivo(true, pagina))
                .thenReturn(new PageImpl<>(List.of(criarProduto(1L, "Cerveja", true))));

        Page<ProdutoResponseDTO> resultado = produtoService.listarTodos(false, Role.CAIXA, pagina);

        assertThat(resultado.getContent()).hasSize(1);
        verify(produtoRepository).findByAtivo(true, pagina);
    }

    @Test
    @DisplayName("listarTodos: ADMIN pedindo inativos recebe inativos")
    void listarTodos_adminPedindoInativos_respeitaFiltroSolicitado() {
        Pageable pagina = PageRequest.of(0, 10);
        when(produtoRepository.findByAtivo(false, pagina))
                .thenReturn(new PageImpl<>(List.of(criarProduto(2L, "Whisky", false))));

        Page<ProdutoResponseDTO> resultado = produtoService.listarTodos(false, Role.ADMIN, pagina);

        assertThat(resultado.getContent()).hasSize(1);
        verify(produtoRepository).findByAtivo(false, pagina);
    }

    // atualizar

    @Test
    @DisplayName("atualizar: nome que pertence a outro produto lança NomeDuplicadoException")
    void atualizar_nomeDeOutroProduto_lancaNomeDuplicado() {
        Produto existente = criarProduto(1L, "Cerveja A", true);
        Produto outro = criarProduto(2L, "Cerveja B", true);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(existente));
        when(produtoRepository.findByNomeIgnoreCase("Cerveja B")).thenReturn(Optional.of(outro));

        ProdutoUpdateRequestDTO update = new ProdutoUpdateRequestDTO();
        update.setNome("Cerveja B");

        assertThatThrownBy(() -> produtoService.atualizar(1L, update, Role.ADMIN))
                .isInstanceOf(NomeDuplicadoException.class);

        verify(produtoRepository, never()).save(any());
    }

    @Test
    @DisplayName("atualizar: atualização parcial muda só o campo enviado")
    void atualizar_apenasDescricao_mantemOsDemaisCampos() {
        Produto existente = criarProduto(1L, "Cerveja A", true);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(existente));

        ProdutoUpdateRequestDTO update = new ProdutoUpdateRequestDTO();
        update.setDescricao("Nova descrição");

        produtoService.atualizar(1L, update, Role.ADMIN);

        assertThat(existente.getNome()).isEqualTo("Cerveja A");
        assertThat(existente.getDescricao()).isEqualTo("Nova descrição");
        verify(produtoRepository).save(existente);
    }

    // deletar - desativar

    @Test
    @DisplayName("deletarPorId: desativa o produto, não apaga do banco")
    void deletarPorId_produtoExistente_desativaSemApagar() {
        Produto existente = criarProduto(1L, "Cerveja A", true);
        when(produtoRepository.findById(1L)).thenReturn(Optional.of(existente));

        produtoService.deletarPorId(1L);

        assertThat(existente.getAtivo()).isFalse();
        verify(produtoRepository).save(existente);
        verify(produtoRepository, never()).delete(any(Produto.class));
    }

    @Test
    @DisplayName("deletarPorId: produto inexistente lança ResourceNotFoundException")
    void deletarPorId_produtoInexistente_lancaNaoEncontrado() {
        when(produtoRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> produtoService.deletarPorId(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(MENSAGEM_NAO_ENCONTRADO);
    }

    // apoio

    private Produto criarProduto(Long id, String nome, boolean ativo) {
        return Produto.builder()
                .id(id)
                .nome(nome)
                .categoria("Bebidas")
                .ativo(ativo)
                .build();
    }
}
