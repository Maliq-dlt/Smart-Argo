CREATE TABLE public.unit_creation_receipt (
  account_id uuid NOT NULL REFERENCES public.account(id) ON DELETE CASCADE,
  request_id uuid NOT NULL,
  product_id uuid NOT NULL,
  profile_id uuid NOT NULL,
  label_hash bytea NOT NULL,
  unit_id uuid NOT NULL REFERENCES public.unit(id) ON DELETE CASCADE,
  PRIMARY KEY (account_id,request_id)
);
ALTER TABLE public.unit_creation_receipt ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.unit_creation_receipt FROM PUBLIC,anon,authenticated;

CREATE FUNCTION public.create_my_unit_once(p_request_id uuid,p_product_id uuid,p_profile_version_id uuid,p_label text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog,public AS $$
DECLARE aid uuid; prior public.unit_creation_receipt; result jsonb; label_hash bytea;
BEGIN
  IF NOT public.current_auth_session() THEN RETURN jsonb_build_object('ok',false,'code','unauthorized'); END IF;
  SELECT id INTO aid FROM public.account WHERE auth_user_id=auth.uid();
  IF aid IS NULL OR p_request_id IS NULL THEN RETURN jsonb_build_object('ok',false,'code','invalid_request'); END IF;
  label_hash := sha256(convert_to(btrim(p_label),'UTF8'));
  PERFORM pg_advisory_xact_lock(hashtextextended(aid::text || p_request_id::text,0));
  SELECT * INTO prior FROM public.unit_creation_receipt WHERE account_id=aid AND request_id=p_request_id;
  IF FOUND THEN
    IF (prior.product_id,prior.profile_id,prior.label_hash) IS DISTINCT FROM (p_product_id,p_profile_version_id,label_hash) THEN
      RETURN jsonb_build_object('ok',false,'code','request_conflict');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM public.ownership WHERE product_id=p_product_id AND account_id=aid AND end_at IS NULL) THEN
      RETURN jsonb_build_object('ok',false,'code','product_unavailable');
    END IF;
    RETURN jsonb_build_object('ok',true,'unit_id',prior.unit_id);
  END IF;
  result := public.create_my_unit(p_product_id,p_profile_version_id,p_label);
  IF (result->>'ok')::boolean THEN
    INSERT INTO public.unit_creation_receipt VALUES(aid,p_request_id,p_product_id,p_profile_version_id,label_hash,(result->>'unit_id')::uuid);
  END IF;
  RETURN result;
END $$;
REVOKE ALL ON FUNCTION public.create_my_unit_once(uuid,uuid,uuid,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.create_my_unit_once(uuid,uuid,uuid,text) TO authenticated;
