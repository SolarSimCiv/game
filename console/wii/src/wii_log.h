/* A log that survives crashes and freezes: every line is on the SD card before the next step starts. */
#ifndef WII_LOG_H
#define WII_LOG_H
void wii_log_screen_init(void);              /* before anything else: steps show on the television until the first picture */
void wii_log_file_init(const char* homeDir); /* once the card is ready */
void wii_log(const char* fmt, ...) __attribute__((format(printf, 1, 2)));
void wii_log_write(const char* s, int len);  /* text that brings its own line ends */
void wii_log_frame_begin(void);
void wii_log_frame_step(const char* step);   /* written out for the first few frames only */
void wii_log_frame_done(void);
int wii_log_on_screen(void);                 /* still showing the steps? */
void wii_log_close(void);
void wii_log_fifo(void* base, int size);     /* the graphics chip's queue */
void wii_log_bad_shapes(int corners);
#endif
