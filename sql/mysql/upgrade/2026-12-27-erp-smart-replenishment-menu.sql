-- Register the page next to ERP product stock. Grant the page through role
-- management if needed; its APIs still require both existing ERP permissions.
START TRANSACTION;

INSERT INTO system_menu (
    name, permission, type, sort, parent_id, path, icon, component, component_name,
    status, visible, keep_alive, always_show, creator, updater
)
SELECT '智能补货', '', 2, 2, parent.id, 'smart-replenishment', 'ep:data-line',
       'erp/stock/replenishment/index', 'ErpSmartReplenishment',
       0, b'1', b'1', b'1', '1', '1'
FROM system_menu parent
JOIN system_menu erp ON erp.id = parent.parent_id AND erp.type = 1 AND erp.path = '/erp' AND erp.deleted = b'0'
WHERE parent.type = 1 AND parent.path = 'stock' AND parent.deleted = b'0'
  AND NOT EXISTS (
      SELECT 1 FROM system_menu existing
      WHERE existing.parent_id = parent.id AND existing.path = 'smart-replenishment' AND existing.deleted = b'0'
  );

COMMIT;
