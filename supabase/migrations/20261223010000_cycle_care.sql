-- Observations for a plant without a unit never enter the sensor journal.
CREATE TABLE public.cycle_care (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  account_id uuid NOT NULL REFERENCES public.account(id) ON DELETE RESTRICT,
  cycle_id uuid NOT NULL REFERENCES public.plant_cycle(id) ON DELETE RESTRICT,
  request_id uuid NOT NULL,
  kind text NOT NULL CHECK (kind IN ('watering','fertilizing','inspection','note')),
  observed_at timestamptz NOT NULL CHECK (isfinite(observed_at)),
  created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  amount_ml numeric CHECK (amount_ml > 0 AND amount_ml <= 100000),
  notes text NOT NULL CHECK (length(notes)<=2000 AND octet_length(notes)<=8000 AND notes=btrim(notes)),
  UNIQUE(account_id,request_id),
  CHECK ((kind='watering' AND amount_ml IS NOT NULL) OR (kind<>'watering' AND amount_ml IS NULL)),
  CHECK (kind<>'note' OR length(notes)>0)
);
CREATE INDEX cycle_care_page ON public.cycle_care(cycle_id,observed_at DESC,id DESC);
CREATE INDEX cycle_care_rate ON public.cycle_care(account_id,created_at);
ALTER TABLE public.cycle_care ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.cycle_care FROM PUBLIC,anon,authenticated,service_role;

CREATE POLICY cycle_care_read ON public.cycle_care FOR SELECT TO authenticated USING (
  (SELECT public.current_auth_session()) AND account_id IN (SELECT id FROM public.account WHERE auth_user_id = (SELECT auth.uid()))
);

CREATE FUNCTION public.append_my_cycle_care(p_cycle_id uuid,p_request_id uuid,p_kind text,p_observed_at timestamptz,p_amount_ml numeric DEFAULT NULL,p_notes text DEFAULT '') RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE aid uuid; planted date; attached uuid; entry public.cycle_care; sid uuid; clean text;
BEGIN
  IF NOT public.current_auth_session() THEN RETURN jsonb_build_object('ok',false,'code','unauthorized','message','Active session required.'); END IF;
  clean:=btrim(p_notes);
  IF p_request_id IS NULL OR p_kind IS NULL OR p_kind NOT IN ('watering','fertilizing','inspection','note') OR p_observed_at IS NULL OR NOT isfinite(p_observed_at)
    OR p_observed_at>clock_timestamp()+interval '5 minutes' OR clean IS NULL OR length(clean)>2000 OR octet_length(clean)>8000
    OR (p_kind='note' AND clean='') OR (p_kind='watering' AND (p_amount_ml IS NULL OR NOT (p_amount_ml>0 AND p_amount_ml<=100000)))
    OR (p_kind<>'watering' AND p_amount_ml IS NOT NULL) THEN
    RETURN jsonb_build_object('ok',false,'code','invalid_request','message','Invalid care observation.'); END IF;
  -- Serialize retries and the per-account limit with planting, replacement and unit assignment.
  SELECT id INTO aid FROM public.account WHERE auth_user_id=auth.uid() FOR UPDATE;
  SELECT c.planted_on,s.unit_id INTO planted,attached FROM public.plant_cycle c
    JOIN public.garden_slot s ON s.id=c.slot_id AND s.account_id=c.account_id
    WHERE c.id=p_cycle_id AND c.account_id=aid AND c.ended_on IS NULL FOR SHARE;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok',false,'code','cycle_unavailable','message','Active owned plant required.'); END IF;
  sid:=(auth.jwt()->>'session_id')::uuid;
  PERFORM 1 FROM auth.sessions WHERE id=sid AND user_id=auth.uid() FOR SHARE;
  IF NOT FOUND OR NOT public.current_auth_session() THEN RETURN jsonb_build_object('ok',false,'code','unauthorized','message','Active session required.'); END IF;
  IF attached IS NOT NULL THEN RETURN jsonb_build_object('ok',false,'code','use_unit_journal','message','Use the attached unit journal.'); END IF;
  IF (p_observed_at AT TIME ZONE 'Asia/Jakarta')::date < planted THEN
    RETURN jsonb_build_object('ok',false,'code','invalid_request','message','Observation predates planting.'); END IF;
  SELECT * INTO entry FROM public.cycle_care WHERE account_id=aid AND request_id=p_request_id;
  IF FOUND THEN
    IF entry.cycle_id<>p_cycle_id OR entry.kind<>p_kind OR entry.observed_at<>p_observed_at OR entry.amount_ml IS DISTINCT FROM p_amount_ml OR entry.notes<>clean THEN
      RETURN jsonb_build_object('ok',false,'code','request_conflict','message','Request identity already used for another observation.'); END IF;
    RETURN jsonb_build_object('ok',true,'entry',to_jsonb(entry)-ARRAY['account_id','request_id'],'idempotent',true);
  END IF;
  IF (SELECT count(*) FROM public.cycle_care WHERE account_id=aid AND created_at>clock_timestamp()-interval '1 minute')>=20 THEN
    RETURN jsonb_build_object('ok',false,'code','rate_limited','message','Care journal write limit reached.'); END IF;
  INSERT INTO public.cycle_care(account_id,cycle_id,request_id,kind,observed_at,amount_ml,notes)
    VALUES(aid,p_cycle_id,p_request_id,p_kind,p_observed_at,p_amount_ml,clean) RETURNING * INTO entry;
  RETURN jsonb_build_object('ok',true,'entry',to_jsonb(entry)-ARRAY['account_id','request_id'],'idempotent',false);
END $$;

CREATE FUNCTION public.read_my_cycle_care(p_since timestamptz DEFAULT NULL) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE aid uuid; sid uuid; entries jsonb;
BEGIN
  IF NOT public.current_auth_session() THEN RETURN jsonb_build_object('ok',false,'code','unauthorized','message','Active session required.'); END IF;
  IF NOT isfinite(p_since) THEN RETURN jsonb_build_object('ok',false,'code','invalid_request','message','Invalid journal range.'); END IF;
  SELECT id INTO aid FROM public.account WHERE auth_user_id=auth.uid() FOR SHARE;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok',false,'code','unauthorized','message','Account required.'); END IF;
  sid:=(auth.jwt()->>'session_id')::uuid;
  PERFORM 1 FROM auth.sessions WHERE id=sid AND user_id=auth.uid() FOR SHARE;
  IF NOT FOUND OR NOT public.current_auth_session() THEN RETURN jsonb_build_object('ok',false,'code','unauthorized','message','Active session required.'); END IF;
  -- ponytail: return the latest 500 rows without paging. Add an (observed_at,id) cursor if older entries are needed.
  SELECT coalesce(jsonb_agg(to_jsonb(page) ORDER BY observed_at DESC,id DESC),'[]') INTO entries FROM (
    SELECT j.id,j.cycle_id,j.kind,j.observed_at,j.created_at,j.amount_ml,j.notes
    FROM public.cycle_care j JOIN public.plant_cycle c ON c.id=j.cycle_id AND c.account_id=j.account_id
    WHERE j.account_id=aid AND c.ended_on IS NULL AND j.observed_at>=coalesce(p_since,now()-interval '400 days')
    ORDER BY j.observed_at DESC,j.id DESC LIMIT 500
  ) page;
  RETURN jsonb_build_object('ok',true,'entries',entries);
END $$;

REVOKE ALL ON FUNCTION public.append_my_cycle_care(uuid,uuid,text,timestamptz,numeric,text),public.read_my_cycle_care(timestamptz) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.append_my_cycle_care(uuid,uuid,text,timestamptz,numeric,text),public.read_my_cycle_care(timestamptz) TO authenticated;

CREATE OR REPLACE FUNCTION public.purge_due_account_deletions(p_limit integer DEFAULT 20) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, public AS $$
DECLARE d public.account_deletion; u uuid; n integer := 0;
BEGIN
  PERFORM set_config('smart_agro.purging', 'on', true);
  FOR d IN SELECT * FROM public.account_deletion WHERE cancelled_at IS NULL AND purged_at IS NULL AND purge_after <= clock_timestamp()
    ORDER BY purge_after LIMIT least(greatest(coalesce(p_limit, 20), 1), 200) FOR UPDATE SKIP LOCKED LOOP
    SELECT auth_user_id INTO u FROM public.account WHERE id = d.account_id FOR UPDATE;
    DELETE FROM public.community_contribution WHERE account_id = d.account_id;
    DELETE FROM public.care_journal WHERE account_id = d.account_id;
    DELETE FROM public.explanation_attempt WHERE account_id = d.account_id;
    DELETE FROM public.cycle_care WHERE account_id = d.account_id;
    DELETE FROM public.plant_cycle WHERE account_id = d.account_id;
    DELETE FROM public.garden_slot WHERE account_id = d.account_id;
    DELETE FROM public.garden_site WHERE account_id = d.account_id;
    DELETE FROM public.account_avatar WHERE account_id = d.account_id;
    DELETE FROM public.activation_nonce WHERE account_id = d.account_id;
    UPDATE public.account SET display_name = 'Akun dihapus', auth_subject = 'deleted:' || id::text, auth_user_id = NULL WHERE id = d.account_id;
    IF u IS NOT NULL THEN
      DELETE FROM public.security_event WHERE user_id = u;
      -- Email, identities, sessions, authenticators and recovery codes go with the GoTrue user.
      DELETE FROM auth.users WHERE id = u;
    END IF;
    UPDATE public.account_deletion SET purged_at = clock_timestamp(), released = '{}' WHERE account_id = d.account_id;
    n := n + 1;
  END LOOP;
  PERFORM set_config('smart_agro.purging', 'off', true);
  RETURN jsonb_build_object('ok',true,'purged',n);
END $$;
