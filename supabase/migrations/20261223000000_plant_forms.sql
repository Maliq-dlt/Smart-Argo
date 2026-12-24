INSERT INTO public.plant_species(species_id, name, tier) VALUES
  (5,'Hortensia','belajar'),
  (101,'Perdu','belajar'),
  (102,'Daun lebar','belajar'),
  (103,'Daun tegak','belajar'),
  (104,'Menjuntai','belajar'),
  (105,'Berdaging','belajar'),
  (106,'Berbunga','belajar')
ON CONFLICT (species_id) DO NOTHING;
