package com.abhijeetydv.silobackend.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "silo.showcase.cleanup.enabled=false"
})
@ActiveProfiles("test")
class ShowcaseCleanupServiceDisabledTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void cleanupServiceBeanIsNotRegisteredWhenDisabledOrOmitted() {
        assertThat(applicationContext.getBeansOfType(ShowcaseCleanupService.class)).isEmpty();
    }

    @Test
    void cleanupFailurePropagatesToAbortStartupWithoutClearingHierarchyCache() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
        RoleHierarchyService roleHierarchyService = mock(RoleHierarchyService.class);

        doAnswer(invocation -> {
            Consumer<TransactionStatus> callback = invocation.getArgument(0);
            callback.accept(mock(TransactionStatus.class));
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        when(jdbcTemplate.queryForObject(anyString(), any(Class.class), any()))
                .thenReturn(null);
        when(jdbcTemplate.update(anyString()))
                .thenThrow(new DataAccessResourceFailureException("Simulated DB failure"));

        ShowcaseCleanupService service = new ShowcaseCleanupService(
                jdbcTemplate, transactionTemplate, roleHierarchyService);

        assertThatThrownBy(service::afterPropertiesSet)
                .isInstanceOf(DataAccessResourceFailureException.class)
                .hasMessageContaining("Simulated DB failure");

        verify(roleHierarchyService, never()).clearCache();
    }
}
