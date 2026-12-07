-- Run against a migrated local test database as postgres. All fixtures roll back.
BEGIN;
DO $$
DECLARE
  usr uuid := gen_random_uuid(); sid uuid := gen_random_uuid(); aid uuid := gen_random_uuid();
  other_user uuid := gen_random_uuid(); other_session uuid := gen_random_uuid();
  prod uuid := gen_random_uuid(); dev uuid := gen_random_uuid(); own uuid := gen_random_uuid();
  prof uuid := gen_random_uuid(); contrib uuid := gen_random_uuid(); version_id uuid := gen_random_uuid();
  policy_id uuid := gen_random_uuid(); req uuid := gen_random_uuid(); event uuid := gen_random_uuid();
  window_id uuid; created jsonb; wallet jsonb;
  held_case uuid; second_case uuid; decision_req uuid := gen_random_uuid();
  meter_end timestamptz; wh numeric;
BEGIN
  INSERT INTO auth.users(id) VALUES(usr),(other_user);
  INSERT INTO auth.sessions(id,user_id) VALUES(sid,usr),(other_session,other_user);
  INSERT INTO public.account(id,auth_subject,auth_user_id,display_name) VALUES(aid,usr::text,usr,'Owner test');
  INSERT INTO public.account(auth_subject,auth_user_id,display_name) VALUES(other_user::text,other_user,'Other test');
  INSERT INTO public.product(id,serial_public,variant,issuer_signature) VALUES(prod,prod::text,'garden','test');
  INSERT INTO public.ownership(id,account_id,product_id,start_at) VALUES(own,aid,prod,now()-interval '1 week');
  INSERT INTO public.device(id,product_id,public_key) VALUES(dev,prod,dev::text);
  INSERT INTO public.plant_profile(id,species_variety,context_scope) VALUES(prof,prof::text,'test');
  INSERT INTO public.contribution(id,profile_id,author_account_id,source_method_license,evidence_ref,proposed_parameters,status)
    VALUES(contrib,prof,aid,'test','test','{}','approved');
  INSERT INTO public.profile_version(id,profile_id,contribution_id,version,parameters_and_scope,evidence_level)
    VALUES(version_id,prof,contrib,1,'{}','test');
  INSERT INTO public.energy_window(device_id,boot_id,start_at,end_at,solar_harvest_wh,load_wh,evidence_quality,ownership_id)
    SELECT dev,dev::text,stop-i*interval '15 minutes',stop-(i-1)*interval '15 minutes',2,1,'verified_meter',own
    FROM generate_series(1,120) i CROSS JOIN (SELECT date_bin(interval '15 minutes',now(),timestamptz '1970-01-01Z') stop) period;
  SELECT id INTO window_id FROM public.energy_window WHERE ownership_id=own LIMIT 1;
  INSERT INTO public.reward_event(id,account_id,energy_window_id,source_event_key,policy_version,verification_status,points)
    VALUES(event,aid,window_id,event::text,'test','verified',4);
  INSERT INTO public.ledger_entry(account_id,reward_event_id,signed_points,idempotency_key,note) VALUES(aid,event,4,event::text,'test');
  INSERT INTO public.reward_policy(id,version,wh_per_point,daily_point_cap,halving_days,created_at)
    VALUES(policy_id,policy_id::text,10,6,30,now()-interval '31 days');
  UPDATE public.reward_program SET active_policy_id=policy_id WHERE singleton;
  INSERT INTO public.reward_energy_carry VALUES(aid,policy_id,0,3);

  ASSERT NOT has_function_privilege('anon','public.my_energy_summary(integer)','EXECUTE');
  ASSERT NOT has_function_privilege('anon','public.create_my_unit_once(uuid,uuid,uuid,text)','EXECUTE');
  ASSERT NOT has_function_privilege('authenticated','public.energy_points_used(uuid,timestamptz)','EXECUTE');
  SET LOCAL ROLE authenticated;
  ASSERT public.my_energy_summary(7)->>'code'='unauthorized';
  PERFORM set_config('request.jwt.claims',jsonb_build_object('sub',usr,'session_id',sid,'aal','aal1')::text,true);
  ASSERT public.my_energy_summary(32)->>'code'='invalid_range';
  wallet := public.my_energy_summary(7);
  ASSERT jsonb_array_length(wallet->'days')=7;
  ASSERT (SELECT sum((d->>'solar_wh')::numeric) FROM jsonb_array_elements(wallet->'days') d)=240;
  ASSERT (wallet#>>'{days,6,credited_points}')::integer=4;
  ASSERT (wallet#>>'{policy,effective_wh_per_point}')::numeric=20 AND (wallet#>>'{policy,remainder_wh}')::numeric=6;
  created := public.create_my_unit_once(req,prod,version_id,'Cabai');
  ASSERT created->>'ok'='true';
  ASSERT public.create_my_unit_once(req,prod,version_id,'Cabai')=created;
  ASSERT public.create_my_unit_once(req,prod,version_id,'Bawang')->>'code'='request_conflict';

  PERFORM set_config('request.jwt.claims',jsonb_build_object('sub',other_user,'session_id',other_session,'aal','aal1')::text,true);
  wallet := public.my_energy_summary(7);
  ASSERT (SELECT sum((d->>'solar_wh')::numeric+(d->>'credited_points')::numeric) FROM jsonb_array_elements(wallet->'days') d)=0;
  ASSERT (wallet#>>'{policy,remainder_wh}')::numeric=0;
  ASSERT public.create_my_unit_once(req,prod,version_id,'Cabai')->>'code'='product_unavailable';
  RESET ROLE;
  -- At 4/6 energy points, a merchandise refund must leave room for one regular
  -- point and one reviewed point. Both paths must stop after the sixth point.
  INSERT INTO public.reward_event(account_id,source_event_key,policy_version,verification_status,points)
    VALUES(aid,'case:'||req,'case-review','verified',2) RETURNING id INTO event;
  INSERT INTO public.ledger_entry(account_id,reward_event_id,signed_points,idempotency_key,note)
    VALUES(aid,event,2,'case:'||req,'Reward case decision: refund');
  UPDATE public.account SET access_roles=ARRAY['operator'] WHERE auth_user_id=other_user;
  INSERT INTO auth.mfa_factors(id,user_id,status,factor_type)
    VALUES(gen_random_uuid(),other_user,'verified','totp');
  PERFORM set_config('request.jwt.claims',jsonb_build_object('sub',other_user,'session_id',other_session,'aal','aal2',
    'amr',jsonb_build_array(jsonb_build_object('method','totp','timestamp',floor(extract(epoch FROM now())))))::text,true);
  INSERT INTO public.energy_meter(id,device_id,public_key,calibration_ref,eligible_load_ref,valid_from,valid_until,max_power_w,created_by)
    VALUES(req,dev,dev::text,'test','test',now()-interval '7 days',now()+interval '1 day',500,aid);
  FOR i IN 1..4 LOOP
    meter_end := date_bin(interval '15 minutes',now(),timestamptz '1970-01-01Z')-interval '2 days'+i*interval '15 minutes';
    wh := CASE WHEN i<=2 THEN 120 ELSE 10 END;
    INSERT INTO public.energy_window(device_id,boot_id,start_at,end_at,solar_harvest_wh,load_wh,evidence_quality,ownership_id,
        meter_id,payload,signature,payload_sha256,solar_start_wh,solar_end_wh,load_start_wh,load_end_wh)
      VALUES(dev,req::text,meter_end-interval '15 minutes',meter_end,wh,wh,'verified_meter',own,
        req,'fixture','test',encode(digest('fixture','sha256'),'hex'),0,wh,0,wh) RETURNING id INTO window_id;
    created := public.credit_energy_reward(window_id,aid);
    IF i<=2 THEN
      ASSERT created->>'reason'='held_for_review', created::text;
      IF i=1 THEN held_case := (created->>'case_id')::uuid; ELSE second_case := (created->>'case_id')::uuid; END IF;
      ASSERT public.operator_take_reward_case((created->>'case_id')::uuid,gen_random_uuid())->>'ok'='true';
    ELSIF i=3 THEN
      ASSERT created->>'reason'='credited' AND (created->>'credited')::int=1, created::text;
      ASSERT public.credit_energy_reward(window_id,aid)->>'reason'='already_credited';
      created := public.operator_decide_reward_case(held_case,decision_req,'upheld',1,'verified');
      ASSERT (created->>'credited_points')::int IS NOT DISTINCT FROM 1, created::text;
      ASSERT public.operator_decide_reward_case(held_case,decision_req,'upheld',1,'verified')->>'idempotent'='true';
    ELSE
      ASSERT created->>'reason'='daily_cap' AND (created->>'credited')::int=0, created::text;
      ASSERT public.operator_decide_reward_case(second_case,gen_random_uuid(),'upheld',1,'verified')->>'code'='state_conflict';
    END IF;
  END LOOP;
  ASSERT (SELECT sum(points) FROM public.reward_event WHERE account_id=aid AND energy_window_id IS NOT NULL)=6;
END $$;
ROLLBACK;
