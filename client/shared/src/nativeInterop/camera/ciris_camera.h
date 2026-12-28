// The camera's receiver for iOS calls. Why it isn't a Kotlin object: cinterop/camera.def.
#ifndef CIRIS_CAMERA_H
#define CIRIS_CAMERA_H

#import <AVFoundation/AVFoundation.h>
#import <objc/runtime.h>

#if !__has_feature(objc_arc)
#error "camera.def asks for ARC: without it every receiver would be kept for good"
#endif

// The block the receiver passes pictures to. It is the receiver's own (OBJC_ASSOCIATION_COPY)
// and goes with it.
static const char ciris_on_sample_key;

static void ciris_did_output(id self, SEL _cmd, AVCaptureOutput *output, CMSampleBufferRef sampleBuffer, AVCaptureConnection *connection) {
    void (^onSample)(CMSampleBufferRef) = objc_getAssociatedObject(self, &ciris_on_sample_key);
    if (onSample) onSample(sampleBuffer);
}

// The class is made while the app runs, because Kotlin 2.0.21's cinterop stops at an
// @implementation (CXCursor_ObjCImplementationDecl).
static inline id<AVCaptureVideoDataOutputSampleBufferDelegate> ciris_frame_receiver(void (^onSample)(CMSampleBufferRef sampleBuffer)) {
    static Class made;
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        Protocol *p = @protocol(AVCaptureVideoDataOutputSampleBufferDelegate);
        SEL s = @selector(captureOutput:didOutputSampleBuffer:fromConnection:);
        Class c = objc_allocateClassPair([NSObject class], "CirisFrameReceiver", 0);
        class_addMethod(c, s, (IMP)ciris_did_output, protocol_getMethodDescription(p, s, NO, YES).types);
        class_addProtocol(c, p);
        objc_registerClassPair(c);
        made = c;
    });
    id receiver = [[made alloc] init];
    objc_setAssociatedObject(receiver, &ciris_on_sample_key, onSample, OBJC_ASSOCIATION_COPY);
    return receiver;
}

#endif
