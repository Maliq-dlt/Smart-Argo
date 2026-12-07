-- Account-local read model. The ledger and the crediting rules remain the source of truth.
CREATE FUNCTION public.my_energy_summary(p_days integer DEFAULT 7) RETURNS jsonb
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog,public AS $$
DECLARE
  owner_id uuid;
  today date := (statement_timestamp() AT TIME ZONE 'UTC')::date;
  since timestamptz;
  days jsonb;
  progress jsonb;
BEGIN
  IF NOT public.current_auth_session() THEN
    RETURN jsonb_build_object('ok',false,'code','unauthorized');
  END IF;
  IF p_days IS NULL OR p_days NOT BETWEEN 1 AND 31 THEN
    RETURN jsonb_build_object('ok',false,'code','invalid_range');
  END IF;
  SELECT id INTO owner_id FROM public.account WHERE auth_user_id=auth.uid();
  IF owner_id IS NULL THEN RETURN jsonb_build_object('ok',false,'code','account_unavailable'); END IF;
  since := (today - (p_days-1))::timestamp AT TIME ZONE 'UTC';

  WITH energy AS (
    SELECT (w.start_at AT TIME ZONE 'UTC')::date AS day, count(*) AS windows,
      sum(w.solar_harvest_wh) AS solar_wh, sum(w.load_wh) AS load_wh
    FROM public.energy_window w JOIN public.ownership o ON o.id=w.ownership_id
    WHERE o.account_id=owner_id AND w.evidence_quality='verified_meter'
      AND w.start_at>=since AND w.end_at<=statement_timestamp()
    GROUP BY 1
  ), credits AS (
    SELECT (l.created_at AT TIME ZONE 'UTC')::date AS day, sum(l.signed_points) AS points
    FROM public.ledger_entry l JOIN public.reward_event e ON e.id=l.reward_event_id
    WHERE l.account_id=owner_id AND e.account_id=owner_id AND e.energy_window_id IS NOT NULL
      AND e.verification_status='verified' AND l.signed_points>0 AND l.created_at>=since
      AND l.created_at<=statement_timestamp()
    GROUP BY 1
  )
  SELECT jsonb_agg(jsonb_build_object('day',d.day,'windows',coalesce(windows,0),
    'solar_wh',coalesce(solar_wh,0),'load_wh',coalesce(load_wh,0),'credited_points',coalesce(points,0)) ORDER BY d.day)
    INTO days FROM (SELECT today-i AS day FROM generate_series(0,p_days-1) i) d
    LEFT JOIN energy USING(day) LEFT JOIN credits USING(day);

  SELECT jsonb_build_object('version',p.version,'wh_per_point',p.wh_per_point,
    'era',r.era,'effective_wh_per_point',p.wh_per_point*power(2::numeric,r.era),
    'remainder_wh',coalesce(c.remainder_wh*power(2::numeric,r.era-c.era),0),
    'daily_cap',p.daily_point_cap,'halving_days',p.halving_days,
    'next_halving_at',date_bin(interval '15 minutes',p.created_at,timestamptz '1970-01-01 00:00Z')
      +(r.era+1)*p.halving_days*interval '24 hours')
    INTO progress FROM public.reward_program program JOIN public.reward_policy p ON p.id=program.active_policy_id
    CROSS JOIN LATERAL (SELECT public.reward_era(p,statement_timestamp()) AS era) r
    LEFT JOIN public.reward_energy_carry c ON c.account_id=owner_id AND c.policy_id=p.id
    WHERE program.singleton;
  RETURN jsonb_build_object('ok',true,'days',days,'policy',progress);
END $$;
REVOKE ALL ON FUNCTION public.my_energy_summary(integer) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.my_energy_summary(integer) TO authenticated;
