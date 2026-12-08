-- Unify TOTP step-up and security-hold checks onto fresh_second_factor() and clock_timestamp() so every value-moving
-- and account-changing RPC rejects malformed amr claims, future TOTP timestamps, and non-UUID session ids uniformly.

CREATE OR REPLACE FUNCTION public.security_hold_until() RETURNS timestamptz
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, public AS $$
  SELECT max(created_at) + interval '24 hours' FROM public.security_event
  WHERE user_id = auth.uid() AND kind IN ('mfa_enabled','password_changed','mfa_recovered')
  HAVING max(created_at) > clock_timestamp() - interval '24 hours'
$$;

CREATE OR REPLACE FUNCTION public.value_action_gate() RETURNS jsonb
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, public AS $$
DECLARE hold timestamptz := public.security_hold_until();
BEGIN
  IF NOT EXISTS (SELECT 1 FROM auth.mfa_factors WHERE user_id = auth.uid() AND status = 'verified' AND factor_type = 'totp') THEN
    RETURN jsonb_build_object('ok',false,'code','mfa_required','message','Two-factor authentication required.'); END IF;
  IF hold IS NOT NULL THEN
    RETURN jsonb_build_object('ok',false,'code','security_hold','message','Paused for 24 hours after a security change.','until',hold); END IF;
  IF NOT public.fresh_second_factor() THEN
    RETURN jsonb_build_object('ok',false,'code','step_up_required','message','Confirm with a fresh authenticator code.'); END IF;
  RETURN NULL;
END $$;

CREATE OR REPLACE FUNCTION public.recently_verified() RETURNS boolean
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, public AS $$
DECLARE s uuid;
BEGIN
  BEGIN s := nullif(auth.jwt()->>'session_id','')::uuid;
  EXCEPTION WHEN invalid_text_representation THEN s := NULL; END;
  RETURN (s IS NOT NULL AND EXISTS (SELECT 1 FROM auth.sessions WHERE id = s AND user_id = auth.uid()
      AND created_at > clock_timestamp() - interval '10 minutes'))
    OR public.fresh_second_factor();
END $$;

CREATE OR REPLACE FUNCTION public.create_transfer_offer(p_product_id uuid) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, public, extensions AS $$
DECLARE p public.product; own public.ownership; code text := upper(encode(gen_random_bytes(16),'hex'));
  tid uuid; expires timestamptz := clock_timestamp() + interval '24 hours'; hold timestamptz;
BEGIN
  IF NOT public.current_auth_session() THEN RETURN jsonb_build_object('ok',false,'code','unauthorized','message','Authentication required.'); END IF;
  IF NOT public.recently_verified() THEN
    RETURN jsonb_build_object('ok',false,'code','reauth_required','message','Sign in again to confirm the transfer.'); END IF;
  hold := public.security_hold_until();
  IF hold IS NOT NULL THEN
    RETURN jsonb_build_object('ok',false,'code','security_hold','message','Paused for 24 hours after a security change.','until',hold); END IF;
  SELECT * INTO p FROM public.product WHERE id = p_product_id FOR UPDATE;
  SELECT o.* INTO own FROM public.ownership o JOIN public.account a ON a.id = o.account_id
    WHERE o.product_id = p_product_id AND o.end_at IS NULL AND a.auth_user_id = auth.uid() FOR UPDATE OF o;
  IF own.id IS NULL OR p.registry_status IS DISTINCT FROM 'active' THEN
    RETURN jsonb_build_object('ok',false,'code','not_owner','message','Active ownership of an active product required.'); END IF;
  UPDATE public.ownership_transfer SET status = 'cancelled', closed_at = clock_timestamp() WHERE product_id = p.id AND status = 'open';
  INSERT INTO public.ownership_transfer(product_id,from_ownership_id,code_hash,expires_at)
    VALUES (p.id, own.id, encode(digest(code,'sha256'),'hex'), expires) RETURNING id INTO tid;
  INSERT INTO public.security_event(user_id,kind,detail) VALUES (auth.uid(),'transfer_created',p.serial_public);
  RETURN jsonb_build_object('ok',true,'transfer_id',tid,'code',code,'expires_at',expires);
END $$;

REVOKE ALL ON FUNCTION public.security_hold_until(), public.value_action_gate(), public.recently_verified() FROM PUBLIC, anon, authenticated;
