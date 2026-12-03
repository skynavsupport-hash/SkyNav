#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// Runs a block and catches an Objective-C exception (Swift can't), e.g. MapLibre refusing a style value.
@interface SNTry : NSObject
/// nil when the block ran through, else the exception's reason.
+ (nullable NSString *)run:(void (NS_NOESCAPE ^)(void))block;
@end

NS_ASSUME_NONNULL_END
