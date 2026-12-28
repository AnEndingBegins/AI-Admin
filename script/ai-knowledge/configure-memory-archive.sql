-- Run on the target ERP database before enabling the existing archive job.
-- Set @erp_agent_tenant_id in this session first when the tenant is not 1.
SET @erp_agent_tenant_id = COALESCE(@erp_agent_tenant_id, 1);

UPDATE infra_job
SET handler_param = CAST(@erp_agent_tenant_id AS CHAR)
WHERE handler_name = 'aiMemoryArchiveJob'
  AND status = 2
  AND deleted = b'0'
  AND (handler_param IS NULL OR TRIM(handler_param) = '')
  AND EXISTS (
      SELECT 1 FROM system_tenant
      WHERE id = @erp_agent_tenant_id AND status = 0 AND deleted = b'0'
  );

SELECT id, handler_name, handler_param, status, cron_expression
FROM infra_job
WHERE handler_name = 'aiMemoryArchiveJob' AND deleted = b'0';
