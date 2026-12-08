-- Performance Advisor fixes (auth_rls_initplan + hot-path unindexed foreign keys):
-- Wrap auth.uid() in scalar subqueries so Postgres evaluates the session identity once per statement instead of per row,
-- and add covering indexes on hot foreign-key lookup/join columns without altering any access policy semantics.

ALTER POLICY phase2_measurement_read ON public.measurement USING (
  (SELECT public.current_auth_session()) AND EXISTS (
    SELECT 1 FROM public.unit u JOIN public.ownership o ON o.product_id = u.product_id
      JOIN public.account a ON a.id = o.account_id
    WHERE u.id = measurement.unit_id AND o.end_at IS NULL AND a.auth_user_id = (SELECT auth.uid())
      AND measurement.measured_at >= o.start_at AND measurement.received_at >= o.start_at
  )
);

ALTER POLICY phase3_contribution_read ON public.contribution USING (
  (SELECT public.current_auth_session()) AND (
    author_account_id IN (SELECT id FROM public.account WHERE auth_user_id = (SELECT auth.uid()))
    OR 'curator' = ANY(public.my_curation_roles())
  )
);

ALTER POLICY phase3_snapshot_read ON public.ai_snapshot USING (
  (SELECT public.current_auth_session()) AND EXISTS (
    SELECT 1 FROM public.ownership o JOIN public.account a ON a.id = o.account_id
    WHERE o.id = ai_snapshot.ownership_id AND o.end_at IS NULL AND a.auth_user_id = (SELECT auth.uid())
  )
);

ALTER POLICY phase4_reward_read ON public.reward_event USING (
  (SELECT public.current_auth_session()) AND account_id IN (SELECT id FROM public.account WHERE auth_user_id = (SELECT auth.uid()))
);

ALTER POLICY phase4_ledger_read ON public.ledger_entry USING (
  (SELECT public.current_auth_session()) AND account_id IN (SELECT id FROM public.account WHERE auth_user_id = (SELECT auth.uid()))
);

ALTER POLICY phase4_redemption_read ON public.redemption USING (
  (SELECT public.current_auth_session()) AND account_id IN (SELECT id FROM public.account WHERE auth_user_id = (SELECT auth.uid()))
);

CREATE INDEX IF NOT EXISTS idx_measurement_device_id ON public.measurement(device_id);
CREATE INDEX IF NOT EXISTS idx_care_journal_unit_id ON public.care_journal(unit_id);
CREATE INDEX IF NOT EXISTS idx_alert_episode_account_id ON public.alert_episode(account_id);
CREATE INDEX IF NOT EXISTS idx_alert_episode_unit_id ON public.alert_episode(unit_id);
CREATE INDEX IF NOT EXISTS idx_alert_episode_device_id ON public.alert_episode(device_id);
CREATE INDEX IF NOT EXISTS idx_energy_window_ownership_id ON public.energy_window(ownership_id);
CREATE INDEX IF NOT EXISTS idx_energy_window_meter_id ON public.energy_window(meter_id);
CREATE INDEX IF NOT EXISTS idx_garden_slot_unit_id ON public.garden_slot(unit_id);
CREATE INDEX IF NOT EXISTS idx_unit_profile_version_id ON public.unit(profile_version_id);
CREATE INDEX IF NOT EXISTS idx_ownership_transfer_from_ownership_id ON public.ownership_transfer(from_ownership_id);
CREATE INDEX IF NOT EXISTS idx_ownership_transfer_to_ownership_id ON public.ownership_transfer(to_ownership_id);
CREATE INDEX IF NOT EXISTS idx_ai_snapshot_device_id ON public.ai_snapshot(device_id);
CREATE INDEX IF NOT EXISTS idx_ai_snapshot_profile_version_id ON public.ai_snapshot(profile_version_id);
CREATE INDEX IF NOT EXISTS idx_redemption_catalog_item_id ON public.redemption(catalog_item_id);
