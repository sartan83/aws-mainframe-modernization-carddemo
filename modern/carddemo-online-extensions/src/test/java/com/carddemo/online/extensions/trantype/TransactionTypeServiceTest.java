package com.carddemo.online.extensions.trantype;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionTypeEntity;
import com.carddemo.data.repository.TransactionCategoryRepository;
import com.carddemo.data.repository.TransactionTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionTypeServiceTest {

    @Mock
    private TransactionTypeRepository typeRepository;
    @Mock
    private TransactionCategoryRepository categoryRepository;

    private TransactionTypeService service;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(LocalDateTime.of(2025, 6, 15, 12, 0, 0), ZoneOffset.UTC);
        service = new TransactionTypeService(typeRepository, categoryRepository, clock);
    }

    @Test
    void listScreenPaginatesSevenRowsAndSupportsWildcardDescriptionFilter() {
        List<TransactionTypeEntity> all = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            all.add(typeEntity(String.format("%02d", i), "Purchase Type " + i));
        }
        when(typeRepository.findAll()).thenReturn(all);
        when(categoryRepository.findByTranTypeOrderByTranCatCdAsc(anyString())).thenReturn(List.of());

        ScreenResponse page0 = service.listScreen(null, null, 0, new CardDemoCommarea());
        assertThat(page0.getNextScreen()).isEqualTo("COTRTLI");
        assertThat((List<?>) page0.getFields().get("rows")).hasSize(7);
        assertThat(page0.getFields().get("hasNext")).isEqualTo(true);

        ScreenResponse page1 = service.listScreen(null, null, 1, new CardDemoCommarea());
        assertThat((List<?>) page1.getFields().get("rows")).hasSize(2);
        assertThat(page1.getFields().get("hasNext")).isEqualTo(false);

        ScreenResponse wildcard = service.listScreen(null, "Purchase*3", 0, new CardDemoCommarea());
        assertThat((List<?>) wildcard.getFields().get("rows")).hasSize(1);
    }

    @Test
    void createUpdateAndDetectNoChange() {
        when(typeRepository.existsById("09")).thenReturn(false);
        when(typeRepository.save(any(TransactionTypeEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionTypeService.OperationResult created = service.create("09", "Cash Advance");
        assertThat(created.success()).isTrue();
        assertThat(created.code()).isEqualTo("CREATED");

        TransactionTypeEntity existing = typeEntity("09", "Cash Advance");
        when(typeRepository.findById("09")).thenReturn(Optional.of(existing));

        TransactionTypeService.OperationResult noChange = service.update("09", "Cash Advance");
        assertThat(noChange.success()).isFalse();
        assertThat(noChange.code()).isEqualTo("NO_CHANGE");

        TransactionTypeService.OperationResult updated = service.update("09", "ATM Cash Advance");
        assertThat(updated.success()).isTrue();
        assertThat(updated.code()).isEqualTo("UPDATED");
        assertThat(existing.getTranTypeDesc()).isEqualTo("ATM Cash Advance");
    }

    @Test
    void deleteEnforcesTrancatgForeignKeyRestriction() {
        TransactionTypeEntity existing = typeEntity("01", "Purchase");
        TransactionCategoryEntity cat = new TransactionCategoryEntity();
        cat.setTranType("01");
        cat.setTranCatCd(1001);
        cat.setTranCatTypeDesc("Grocery");

        when(typeRepository.findById("01")).thenReturn(Optional.of(existing));
        when(categoryRepository.findByTranTypeOrderByTranCatCdAsc("01")).thenReturn(List.of(cat));

        TransactionTypeService.OperationResult blocked = service.delete("01");
        assertThat(blocked.success()).isFalse();
        assertThat(blocked.code()).isEqualTo("FK_RESTRICT");
        verify(typeRepository, never()).deleteById("01");

        when(categoryRepository.findByTranTypeOrderByTranCatCdAsc("01")).thenReturn(List.of());
        TransactionTypeService.OperationResult deleted = service.delete("01");
        assertThat(deleted.success()).isTrue();
        assertThat(deleted.code()).isEqualTo("DELETED");
        verify(typeRepository).deleteById("01");
    }

    private static TransactionTypeEntity typeEntity(String code, String desc) {
        TransactionTypeEntity e = new TransactionTypeEntity();
        e.setTranType(code);
        e.setTranTypeDesc(desc);
        return e;
    }
}
