-- The current player reads course_lessons.video_url. No current entity or API uses this table.
-- A populated legacy deployment must explicitly migrate its videos before cleanup.
DO $$
BEGIN
 IF to_regclass('public.lesson_videos') IS NOT NULL THEN
  IF EXISTS (SELECT 1 FROM public.lesson_videos LIMIT 1) THEN
   RAISE EXCEPTION 'lesson_videos still contains data; migrate videos to course_lessons before removing it';
  END IF;
  DROP TABLE public.lesson_videos;
 END IF;
END $$;
