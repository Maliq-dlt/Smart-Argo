-- Durable per-user rate limit for the Open-Meteo weather proxy so a single account or bot cannot exhaust
-- the shared quota for everyone else (SECURITY.md).
-- ponytail: 12 requests per 5 minutes and 60 per hour per account; tune after measuring real garden refresh traffic.
CREATE TABLE public.weather_request (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX weather_request_user_recent ON public.weather_request(user_id, created_at DESC);
ALTER TABLE public.weather_request ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.weather_request FROM PUBLIC, anon, authenticated;

CREATE FUNCTION public.admit_weather_forecast() RETURNS jsonb
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = pg_catalog, public AS $$
DECLARE u uuid := auth.uid(); ts timestamptz := clock_timestamp();
BEGIN
  IF u IS NULL OR NOT public.current_auth_session() THEN
    RETURN jsonb_build_object('ok', false, 'code', 'unauthorized', 'message', 'Active session required.');
  END IF;
  PERFORM pg_advisory_xact_lock(hashtextextended('smart-agro.weather.v1:' || u::text, 0));
  IF (SELECT count(*) FROM public.weather_request WHERE user_id = u AND created_at > ts - interval '5 minutes') >= 12
    OR (SELECT count(*) FROM public.weather_request WHERE user_id = u AND created_at > ts - interval '1 hour') >= 60 THEN
    RETURN jsonb_build_object('ok', false, 'code', 'rate_limited', 'message', 'Weather request limit reached. Try again later.');
  END IF;
  INSERT INTO public.weather_request(user_id, created_at) VALUES (u, ts);
  RETURN jsonb_build_object('ok', true);
END $$;

REVOKE ALL ON FUNCTION public.admit_weather_forecast() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admit_weather_forecast() TO authenticated;
